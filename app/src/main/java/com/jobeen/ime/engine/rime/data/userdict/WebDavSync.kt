package com.jobeen.ime.engine.rime.data.userdict

import com.jobeen.ime.base.util.appContext
import com.jobeen.ime.base.util.availableBytes
import com.jobeen.ime.base.util.hasEnoughSpace
import com.jobeen.ime.data.manager.BaseMigration
import com.jobeen.ime.data.manager.RimeSyncPrefs
import com.jobeen.ime.engine.rime.daemon.RimeSession
import com.jobeen.ime.engine.rime.data.DataManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.Normalizer
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import com.jobeen.ime.skin.diag.DiagLog

/**
 * 用户词典 WebDAV 同步：把词典导出为文本文件后 PUT 上传，或 GET 下载后合并导入。
 *
 * - 同步目录：服务器地址 + 同步路径（如 https://dav.jianguoyun.com/dav/rime_sync）
 * - 上传：本地导出 -> PUT 到同步目录（同名覆盖），并上传原生快照
 *   <本机标识>/<词典>.userdb.txt 供电脑端原生同步合并
 * - 下载：先 PROPFIND 列出同步目录文件让用户选择 -> GET 到本地 -> 合并导入本地词典
 *   （不删除本地已有词；四端词典名已统一 wanxiang，仍可跨词典名导入）
 * - 导入/导出使用热路径（importUserDictLive/exportUserDictLive），直接对运行中
 *   引擎已打开的词库句柄操作，无需停止 Rime；且一律经 [RimeSession] 的 RimeApi
 *   在引擎线程串行执行，不与引擎查词/学词并发访问同一个 LevelDB
 * - 上传前用 MKCOL 确保同步目录存在；报错时会带上服务器返回的正文以便定位原因
 */
object WebDavSync {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        // 禁止跨协议跳转：HTTPS 同步地址被服务器（被攻破/误配置时）
        // 301 到 HTTP 时，同步口令与词库内容会在那一跳走明文。与其余
        // 固定服务客户端口径一致；https→https 的正常跳转不受影响
        .followSslRedirects(false)
        .build()

    private val textPlain = "text/plain; charset=utf-8".toMediaType()

    /**
     * 同步互斥：此前防并发全靠设置页的 busy 门禁，程序化调用/双入口并发时
     * 两次同步会交错读写同一远端文件。upload 内部的合并下载
     * 走 downloadLocked（已持锁变体），避免 Mutex 不可重入自死锁。
     */
    private val syncMutex = Mutex()

    /** runCatching 不吞取消：CancellationException 原样重抛。 */
    private suspend inline fun <T> runCatchingCancellable(
        block: suspend () -> T,
    ): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

    /**
     * 执行请求并在取消时取消 OkHttp Call：阻塞 execute／读 body
     * 期间协程取消不会先完成，须 onCancelling 时关 Call 打断。
     * Call 被取消抛 IOException，协程已取消时转 CancellationException。
     */
    private suspend inline fun <T> executeUse(
        request: Request,
        block: (Response) -> T,
    ): T {
        val call = client.newCall(request)
        val job = currentCoroutineContext().job
        @OptIn(ExperimentalCoroutinesApi::class, InternalCoroutinesApi::class)
        val handle = job.invokeOnCompletion(onCancelling = true) { call.cancel() }
        try {
            return call.execute().use(block)
        } catch (e: IOException) {
            if (!job.isActive) throw CancellationException("webdav call cancelled")
            throw e
        } finally {
            handle.dispose()
        }
    }

    /** 服务器上的文件名：每本词典一个文件，多设备共用 */
    fun remoteFileName(dictName: String): String = "$dictName.userdict.txt"

    /**
     * Rime 原生同步快照文件名：同步根/<设备标识>/<词典>.userdb.txt，
     * 与其他设备原生同步同一布局（设备标识即 installation_id
     * 角色，本机用同步文件夹 UUID）。电脑端把 sync_dir 指向同一
     * 同步根后，原生同步自动合并本机快照；本机同步时合并其他
     * 设备子目录的快照。
     */
    fun snapshotRemoteFileName(dictName: String): String = "$dictName.userdb.txt"

    private fun remoteUrl(fileName: String): String {
        // 文件名按 path segment 做百分号编码（空格编为 %20 而非 +）
        val encoded = fileName.split("/").joinToString("/") {
            URLEncoder.encode(it, Charsets.UTF_8.name()).replace("+", "%20")
        }
        return "${UserDictPrefs.syncDirUrl()}/$encoded"
    }

    private fun authHeader(): String =
        Credentials.basic(UserDictPrefs.username, UserDictPrefs.password, Charsets.UTF_8)

    private fun checkConfigured() {
        val server = UserDictPrefs.normalizedServer()
        require(server.startsWith("http://") || server.startsWith("https://")) {
            "服务器地址须以 http:// 或 https:// 开头"
        }
        // 默认强制 HTTPS：明文 HTTP 会让账号密码与词典内容在网络上裸奔，
        // 仅当用户在「高级」里手动开启并确认风险后才放行
        require(!server.startsWith("http://") || UserDictPrefs.allowHttp) {
            "服务器使用明文 HTTP，账号密码与词典内容会被明文传输。" +
                "请改用 HTTPS，或在用户词典页的「高级」中开启「允许明文 HTTP」并确认风险后再同步"
        }
        require(!UserDictPrefs.hasUserInfo(server)) {
            "服务器地址不要带账号密码（https://账号:密码@…），账号密码请填在下方字段"
        }
        require(UserDictPrefs.username.isNotBlank()) { "请填写用户名" }
        require(UserDictPrefs.password.isNotEmpty()) { "请填写密码" }
    }

    /** 携带 HTTP 状态码的 WebDAV 错误，便于调用方按状态码分支处理 */
    class WebDavHttpException(val httpCode: Int, message: String) : IllegalStateException(message)

    /**
     * 把错误响应的正文（去空白、截断到 400 字）拼进错误信息，
     * 坚果云等会在正文里写明 403 的具体原因，只看状态码定位不到。
     */
    /** 错误正文只读前 16KB：异常大的错误体不整段进内存。 */
    private const val MAX_ERROR_BODY_BYTES = 16L * 1024

    private fun errorDetail(response: Response): String {
        val body = runCatching {
            val responseBody = response.body ?: return@runCatching ""
            val charset = responseBody.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
            responseBody.source().use { source ->
                source.request(MAX_ERROR_BODY_BYTES)
                val bytes = source.buffer.readByteArray(minOf(source.buffer.size, MAX_ERROR_BODY_BYTES))
                String(bytes, charset)
            }
        }.getOrDefault("")
        if (body.isEmpty()) return ""
        return body.trim().replace(Regex("\\s+"), " ").take(400)
    }

    private fun httpError(action: String, code: Int, detail: String, url: String = ""): WebDavHttpException {
        val base = if (detail.isEmpty()) "${action}失败：HTTP $code" else "${action}失败：HTTP $code（$detail）"
        // 错误信息会进日志与提示：地址只写 host，不写完整 URL。
        val msg = if (url.isEmpty()) base else "$base：${UserDictPrefs.redactedHost(url)}"
        return WebDavHttpException(code, msg)
    }

    /**
     * 确保同步目录存在（MKCOL）。同步路径为空（根目录）时跳过。
     * 目录已存在时返回 405 属正常；其他失败不抛错，后续 PUT 会报出真实原因。
     */
    private suspend fun ensureSyncDir() {
        if (UserDictPrefs.normalizedSyncPath().isEmpty()) return
        val request = Request.Builder()
            .url(UserDictPrefs.syncDirUrl())
            .header("Authorization", authHeader())
            .method("MKCOL", "".toRequestBody(null))
            .build()
        runCatchingCancellable {
            executeUse(request) { response ->
                if (!response.isSuccessful && response.code != 405) {
                    Timber.w("MKCOL ${UserDictPrefs.redactedHost(UserDictPrefs.syncDirUrl())} -> HTTP ${response.code}")
                }
            }
        }.onFailure { Timber.w(it, "MKCOL sync dir failed") }
    }

    // 同步口径（清点 S1 定论施工）：ETag 状态机整套退场——不再
    // PROPFIND 查状态、不再判变、不再记 ETag 基准。下载恒 GET＋合并，
    // 上传恒先下载合并再无条件裸 PUT（第二十批形态），防丢词靠合并
    // 本身。ETag 相关纯函数（captureETag/putPrecondition/
    // remoteChangedDecision/postPutRecheckAdoptable 等）已一并删除。

    // ---- 同步健壮性（2026-10-28 截图 6 项；WebDAV 范围不变，
    // 只加固现有词典/方案同步，皮肤不同步） ----

    /**
     * 本轮上传总量预算：512MB；超出即中止本轮并记日志（不静默截断）。
     *
     * 预算三档（全量口径见 UserDictMergeSafety 顶部）：
     * - 64 MiB：单词典文件（手动导入落盘、单词典下载），
     *   UserDictManager.MAX_DICT_FILE_BYTES；
     * - 256 MiB：目录同步单文件（下载／复读哈希），MAX_SYNC_FILE_BYTES；
     * - 512 MiB：本轮总量——一次同步入口内所有 PUT 共享（方案上传、
     *   目录同步词典上传、单本上传各是独立的一“轮”，各建一个 SyncQuota；
     *   轮内每次 PUT 前 tryAdd，超限即中止该次上传、不覆盖远端）。
     *   方案下载同理单独建一个 SyncQuota：本轮全部下载文件共享
     *   512 MiB，单文件上限取单文件档与配额余量的较小者，超限即
     *   整轮失败、弃暂存（活目录不动）；其余下载只受单文件上限约束。
     */
    internal const val SYNC_RUN_MAX_BYTES = 512L * 1024 * 1024

    /** 下载限速：8MB/s（正常词典/方案下载不受影响，只压超大流）。 */
    internal const val SYNC_DOWNLOAD_BYTES_PER_SECOND = 8L * 1024 * 1024

    /**
     * 上传侧词典名黑名单（纯函数）：只允许简单名——空、含 / 或 \、
     * 含 ..、等于 . 或 ..、含控制字符一律拒绝（防路径穿越与
     * 缓存临时文件名逃逸）。
     */
    internal fun isSafeDictName(dictName: String): Boolean {
        if (dictName.isBlank()) return false
        if (dictName == "." || dictName == "..") return false
        if (dictName.contains("..")) return false
        if ('/' in dictName || '\\' in dictName) return false
        if (dictName.any { it.code < 0x20 || it.code == 0x7f }) return false
        return true
    }

    /**
     * 下载侧远端文件名黑名单（纯函数）：按 / 分段逐段校验——空段、
     * .、..、含 \、含控制字符一律拒绝（百分号编码不洗掉 ..，
     * 故编码前先拦）。远端列表给出的名字同样过此门。
     */
    internal fun isSafeRemoteFile(remoteFile: String): Boolean {
        if (remoteFile.isBlank()) return false
        for (segment in remoteFile.split("/")) {
            if (segment.isEmpty() || segment == "." || segment == "..") return false
            if ('\\' in segment) return false
            if (segment.any { it.code < 0x20 || it.code == 0x7f }) return false
        }
        return true
    }

    /**
     * 远端条目名黑名单（纯函数）：按 / 分段逐段校验——空段、.、..、
     * 含控制字符一律拒绝。PROPFIND 列表给出的名字与拼删除 URL 的
     * 名字都过此门：'..' 段不编码时会被 OkHttp 归一化掉，DELETE
     * 就落到父目录上。反斜杠不在此拦（编码后是 %5C，URL 路径里
     * 不是分隔符），与 [isSafeRemoteFile] 的落盘口径分开。
     */
    internal fun isSafeEntryName(name: String): Boolean {
        if (name.isBlank()) return false
        for (segment in name.split("/")) {
            if (segment.isEmpty() || segment == "." || segment == "..") return false
            if (segment.any { it.code < 0x20 || it.code == 0x7f }) return false
        }
        return true
    }

    /** PROPFIND 响应体上限：Depth 1 列表正常远小于此，超限即拒读（防整包入内存）。 */
    internal const val MAX_PROPFIND_BYTES = 16L * 1024 * 1024

    /** PROPFIND 条目数上限（与方案文件 1000 上限同档）。 */
    internal const val MAX_PROPFIND_ENTRIES = 1000

    /** 目录遍历访问上限（上传收集／方案下载递归共用）。 */
    internal const val MAX_VISITED_DIRS = 1000

    /** 带上限读 PROPFIND 正文：超 [maxBytes] 抛错，调用方按失败处理、不解析半截列表。 */
    internal fun readPropfindBody(
        input: InputStream,
        charset: java.nio.charset.Charset = Charsets.UTF_8,
        maxBytes: Long = MAX_PROPFIND_BYTES,
    ): String {
        val out = ByteArrayOutputStream()
        input.use { it.copyToWithLimit(out, maxBytes) }
        return String(out.toByteArray(), charset)
    }

    private fun readPropfindBody(response: Response): String =
        response.body?.let {
            readPropfindBody(
                it.byteStream(),
                it.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8,
            )
        }.orEmpty()

    /** 本轮总量账本（纯状态，可单测）：超预算时 tryAdd 返回 false。 */
    internal class SyncQuota(private val maxBytes: Long) {
        var usedBytes: Long = 0L
            private set

        val remainingBytes: Long get() = (maxBytes - usedBytes).coerceAtLeast(0L)

        fun tryAdd(bytes: Long): Boolean {
            if (bytes < 0) return false
            if (usedBytes + bytes > maxBytes) return false
            usedBytes += bytes
            return true
        }
    }

    /** 方案下载单文件限额（纯函数）：单文件档与本轮配额余量取小，余量耗尽为 0。 */
    internal fun schemeDownloadFileLimit(quota: SyncQuota): Long =
        minOf(MAX_SYNC_FILE_BYTES, quota.remainingBytes)

    /**
     * 限速等待量（纯函数，可单测）：按恒定速率预算，已读字节超出
     * “速率 × 已耗时” 的部分换算成等待毫秒；未超则 0。
     */
    internal fun throttleWaitMs(
        bytesRead: Long,
        elapsedMs: Long,
        maxBytesPerSecond: Long,
    ): Long {
        if (maxBytesPerSecond <= 0 || bytesRead <= 0 || elapsedMs < 0) return 0L
        val allowedMs = bytesRead * 1000L / maxBytesPerSecond
        return (allowedMs - elapsedMs).coerceAtLeast(0L)
    }

    /**
     * 限速输入流：按恒定速率放行，超速时睡眠（单次睡眠封顶 1 秒，
     * 避免一次长睡拖住取消）。只用于下载流；取消/异常时原样透传。
     */
    internal class ThrottledInputStream(
        private val source: InputStream,
        private val maxBytesPerSecond: Long,
    ) : InputStream() {
        private var bytesRead: Long = 0L
        private val startMs: Long = System.currentTimeMillis()

        override fun read(): Int {
            val value = source.read()
            if (value >= 0) throttle(1)
            return value
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val count = source.read(buffer, offset, length)
            if (count > 0) throttle(count.toLong())
            return count
        }

        override fun close() = source.close()

        private fun throttle(count: Long) {
            bytesRead += count
            val elapsed = System.currentTimeMillis() - startMs
            val wait = throttleWaitMs(bytesRead, elapsed, maxBytesPerSecond)
            if (wait > 0) {
                try {
                    Thread.sleep(wait.coerceAtMost(1000L))
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw InterruptedIOException("throttled read interrupted")
                }
            }
        }
    }

    /** 连接测试四合一：失败时停在哪一步（按检查顺序：可达 → TLS → 凭证 → 远端根）。 */
    enum class ConnectionStep { REACHABLE, TLS, AUTH, ROOT }

    /** 连接测试四合一结果：四项各一布尔 + 失败步 + 状态码 + 异常类名（均元数据）。 */
    data class ConnectionTestResult(
        val reachable: Boolean,
        val tlsOk: Boolean,
        val authOk: Boolean,
        val rootOk: Boolean,
        val failedStep: ConnectionStep?,
        val httpCode: Int?,
        val errorClass: String?,
        val entries: List<RemoteEntry>?,
    )

    /**
     * PUT 前复读的最大次数：每次复读发现远端变化就重合并重导出
     * 再试一次；达到次数后仍变化则 PUT 最新合并结果（残余毫秒
     * 窗口接受），不改成功契约。
     */
    internal const val PUT_REREAD_MAX_ATTEMPTS = 3

    /**
     * 流式 SHA-256（不整段进内存；超限直接失败）。
     * 不关闭输入流，调用方负责关闭（用 use 包住）。
     */
    private fun sha256Stream(input: InputStream, maxBytes: Long): String {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > maxBytes) throw IllegalStateException("内容超限，拒绝哈希")
            digest.update(buffer, 0, n)
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    /**
     * 复读远端词典文件的 SHA-256（流式哈希，不整段进内存）。
     * 远端不存在（404）返回 null；其余失败直接抛错（调用方中止
     * 本次上传，不在未核实的情况下覆盖远端）。只做比较用，不
     * 做写入，不带任何前置条件。必须在后台线程调用。
     */
    private suspend fun fetchRemoteDictHash(fileName: String): String? =
        fetchRemoteUrlHash(remoteUrl(fileName), UserDictManager.MAX_DICT_FILE_BYTES)

    /**
     * 复读远端文件的 SHA-256（按完整 URL）：fetchRemoteDictHash 的
     * 通用版，供目录同步（dirUrl）复用上传侧的复读口径（E-M3）。
     * 404 返回 null；其余失败抛错；超限拒绝哈希。
     */
    private suspend fun fetchRemoteUrlHash(url: String, maxBytes: Long): String? {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", authHeader())
            .header("Accept-Encoding", "identity")
            .get()
            .build()
        executeUse(request) { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) throw httpError("复读远端", response.code, errorDetail(response))
            val body = response.body ?: throw IllegalStateException("复读远端内容为空")
            if (body.contentLength() > maxBytes) {
                throw IllegalStateException("远端文件过大，拒绝复读")
            }
            return body.byteStream().use { sha256Stream(it, maxBytes) }
        }
    }

    /**
     * 远端坏行不中止同步：下载合并跳过的非损坏行原文追加回上传文件，
     * PUT 后远端坏行原样保留、好行照常合并上传，用户词不丢。损坏行
     * （含 U+FFFD）与超长行不是词，直接丢弃。返回回写行数并记日志
     * （只记行数，不记词条内容）。
     */
    internal fun appendPreservedSkippedLines(
        uploadFile: File,
        merge: UserDictMergeSafety.MergeResult,
        dictName: String,
    ): Int {
        val preserved = merge.preservedSkippedFile
        val count = merge.preservedSkippedCount
        if (preserved == null || count == 0) {
            preserved?.delete()
            return 0
        }
        try {
            // 导出文件末尾可能无换行：先补换行，坏行不与末行粘连。
            val needsNewline = uploadFile.length() > 0 &&
                java.io.RandomAccessFile(uploadFile, "r").use { raf ->
                    raf.seek(uploadFile.length() - 1)
                    raf.read() != '\n'.code
                }
            java.io.FileOutputStream(uploadFile, true).buffered().use { out ->
                if (needsNewline) out.write('\n'.code)
                // 流式复制，不把保留行整段读进内存。
                preserved.inputStream().use { it.copyTo(out) }
            }
        } finally {
            preserved.delete()
        }
        Timber.w(
            "webdav upload dict=%s preserved skipped rows=%d (bad rows kept verbatim, sync continues)",
            dictName, count,
        )
        return count
    }

    /**
     * PUT 前复读重试（纯决策循环，不直接碰网络与引擎，便于单测）：
     * 每次复读取当前远端哈希，与上次合并进本地的快照哈希比对；
     * 相等即 PUT，不等则重合并重导出（调用方负责，返回刚合并的
     * 快照哈希）后继续；有限次后仍变化则 PUT 最新合并结果
     * （残余毫秒窗口接受）。复读或合并抛错时直接向上传播
     * （调用方中止本次上传）。耗尽时只记尝试次数元数据（不记
     * 哈希值与词典名）：最终 PUT 仍是无条件裸 PUT，最后一次
     * GET 到 PUT 之间的窗口仍在——复读只能收窄窗口，不能消除
     * 它；消除窗口须前置条件写入，而该方案已被用户否决，本
     * 函数绝不引入 ETag/If-Match。
     */
    internal suspend fun putWithRereadRetry(
        initialHash: String?,
        fetchHash: suspend () -> String?,
        mergeAndReexport: suspend () -> String?,
        put: suspend () -> Unit,
        maxAttempts: Int = PUT_REREAD_MAX_ATTEMPTS,
    ) {
        var last = initialHash
        repeat(maxAttempts) {
            val current = fetchHash()
            if (current == last) {
                put()
                return
            }
            last = mergeAndReexport()
        }
        Timber.w(
            "webdav put reread exhausted attempts=%d, final put proceeds; last-get-to-put window remains",
            maxAttempts,
        )
        put()
    }

    /**
     * PUT 后 HEAD 复核是否需要回读内容核对（纯函数）：HEAD 声明
     * 长度与本地一致才直接算过；缺失、为 0 或不一致都不能据此
     * 判失败——有服务器对 HEAD 恒回 Content-Length 0，PUT 实际
     * 已落盘（真机 2026-12-31：本地 497049、远端报 0，远端
     * 文件随后下载已是新内容）。这类情况回读远端内容哈希核对。
     */
    internal fun uploadHeadNeedsContentVerify(declared: Long?, localLength: Long): Boolean =
        declared != localLength

    /** PUT 后回读内容核对结论：一致／不一致（含远端缺失）／回读失败未知。 */
    internal enum class UploadContentVerdict { MATCH, MISMATCH, UNKNOWN }

    /**
     * 回读远端哈希与本地哈希比对（纯决策，网络由调用方注入）：
     * 哈希一致才算写成功；远端缺失（fetch 返回 null）或哈希不同
     * 算未写成功；回读本身失败算未知，调用方不推翻 PUT 2xx
     * （与 HEAD 失败不推翻的既有口径一致）。
     */
    internal suspend fun uploadContentVerdict(
        localHash: String,
        fetchHash: suspend () -> String?,
    ): UploadContentVerdict = try {
        if (fetchHash() == localHash) UploadContentVerdict.MATCH
        else UploadContentVerdict.MISMATCH
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.w(e, "Upload recheck content fetch failed")
        UploadContentVerdict.UNKNOWN
    }

    /**
     * 上传当前词典到 WebDAV 服务器，返回导出的词条数。
     * 必须在后台线程调用。
     */
    suspend fun upload(dictName: String, session: RimeSession): Result<Int> =
        syncMutex.withLock { uploadLocked(dictName, session) }

    private suspend fun uploadLocked(dictName: String, session: RimeSession): Result<Int> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            checkConfigured()
            // 上传侧黑名单：非法词典名直接拒绝（不拼远端路径、不建临时文件）。
            require(isSafeDictName(dictName)) { "词典名非法，拒绝上传" }
            // 先确保同步目录存在：坚果云对不存在的目录直接返回 403
            ensureSyncDir()
            val fileName = remoteFileName(dictName)
            // 冲突保护：无条件先下载合并进本地再上传，绝不拿本地旧
            // 词库静默覆盖远端较新的内容（清点 S1 定论：不再判变，
            // 恒先合并；原 PROPFIND 状态查询与 Error 中止支一并退
            // 场——S4）。远端文件不存在（GET 404）即首次上传、跳
            // 过合并直接新建；其余下载失败（网络/认证等）中止本
            // 次上传——没合并成就不许覆盖远端。
            runCatchingCancellable { ensureBaseMerge(session) }
                .onFailure { Timber.w(it, "base merge failed, retry next sync") }
            val downloadResult = downloadLocked(dictName, session, preserveSkippedLines = true)
            downloadResult.exceptionOrNull()?.let { e ->
                if (!(e is WebDavHttpException && e.httpCode == 404)) throw e
            }
            // 远端坏行不中止同步：跳过行原文在导出后回写上传文件（见下）。
            // 复读比较的基准：初次下载合并进本地的那份远端快照哈希；
            // 404（远端尚无文件）时基准为空，复读仍为空才算未变。
            val initialSnapshotHash: String? = downloadResult.getOrNull()?.snapshotHash
            // 合并其他设备子目录的原生快照（其他设备写的
            // <设备>/<词典>.userdb.txt）：合并失败不中止本次上传
            // （本机词照常上传，下轮再合并），只记日志。
            runCatchingCancellable { mergeOtherDeviceSnapshots(session, dictName) }
                .onFailure { Timber.w(it, "merge other device snapshots failed: $dictName") }
            val tempFile = File(appContext.cacheDir, "webdav-upload-${dictName}-${System.nanoTime()}.txt")
            try {
                var exportedCount = session.runOnReady {
                    exportUserDictLive(dictName, tempFile.absolutePath)
                }
                if (exportedCount < 0) throw IllegalStateException("导出用户词典失败（码 $exportedCount）")
                downloadResult.getOrNull()?.let {
                    appendPreservedSkippedLines(tempFile, it.merge, dictName)
                }
                // PUT 前复读加固（轻量，不用 ETag/If-Match）：下载合并与
                // PUT 之间远端又被改过时，重合并重导出再试（有限次）；
                // 复读失败（网络/超限）直接中止本次上传，不在未核实
                // 的情况下覆盖远端；有限次后仍变化则 PUT 最新一次
                // 合并结果，残余毫秒窗口（最终复读与 PUT 之间远端
                // 又变了）接受。删除词表链不在此列：它有逐词时间
                // 戳合并加下轮收敛的自有机制，见 syncDeletedWords。
                // 本轮上传配额（512 MiB，SYNC_RUN_MAX_BYTES）：每次 PUT
                // 前记账，超限即中止本次上传、不覆盖远端（与方案上传同口径）。
                val quota = SyncQuota(SYNC_RUN_MAX_BYTES)
                putWithRereadRetry(
                    initialHash = initialSnapshotHash,
                    fetchHash = { fetchRemoteDictHash(fileName) },
                    mergeAndReexport = {
                        val merged = downloadLocked(
                            dictName, session, preserveSkippedLines = true,
                        ).getOrThrow()
                        tempFile.delete()
                        val newCount = session.runOnReady {
                            exportUserDictLive(dictName, tempFile.absolutePath)
                        }
                        if (newCount < 0) throw IllegalStateException("导出用户词典失败（码 $newCount）")
                        appendPreservedSkippedLines(tempFile, merged.merge, dictName)
                        exportedCount = newCount
                        merged.snapshotHash
                    },
                    put = {
                        if (!quota.tryAdd(tempFile.length())) {
                            throw IllegalStateException(
                                "本轮上传总量超限（上限 512 MiB，已传 ${quota.usedBytes} 字节），" +
                                    "本次上传已中止，未覆盖远端",
                            )
                        }
                        val builder = Request.Builder()
                            .url(remoteUrl(fileName))
                            .header("Authorization", authHeader())
                            .put(tempFile.asRequestBody(textPlain))
                        // 无条件裸 PUT，不带任何前置条件（第二十批终局
                        // 形态，Jobeen 口径：上传就是要成功）：第十八批
                        // 「有什么发什么」的 If-Match、弱 ETag 置
                        // 空后仅剩的日期条件 If-Unmodified-Since，在真机上
                        // 都被服务器恒回 412、上传永远失败（两轮真机坐
                        // 实）。防丢词靠上方上传前的下载合并本身：远端较
                        // 新的词已先并进本地、随这份合并结果一起写回，不
                        // 靠前置条件。412 若仍出现（服务器自身原因）走下
                        // 方通用失败口径，不再有专属话术。
                        executeUse(builder.build()) { response ->
                            if (!response.isSuccessful) {
                                throw httpError("上传", response.code, errorDetail(response))
                            }
                            // 成功即完成：不再读响应 ETag、不再补查记基准
                            // （按既定决策，ETag 状态机整套退场）。
                        }
                    },
                )
                // PUT 2xx 后的轻复核（14）：只认“写到了该地址且内容一致”。
                // HEAD 失败/非 2xx 时不推翻 PUT 2xx（只记警告，部分服务
                // 器禁 HEAD）；HEAD 长度缺失/为 0/不一致时不直接判失败，
                // 回读远端内容哈希核对（有服务器对 HEAD 恒回长度 0，
                // PUT 实际已落盘，只看 HEAD 会误报失败）。内容确实不
                // 一致才视为未写成功，不记上传时间、不报成功；回读失
                // 败未知时不推翻 PUT 2xx。
                var headOk = false
                var headDeclared: Long? = null
                try {
                    val head = Request.Builder()
                        .url(remoteUrl(fileName))
                        .header("Authorization", authHeader())
                        .head()
                        .build()
                    executeUse(head) { response ->
                        if (response.isSuccessful) {
                            headOk = true
                            headDeclared =
                                response.header("Content-Length")?.toLongOrNull()
                        } else {
                            Timber.w("Upload recheck HEAD non-2xx: ${response.code}")
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Upload recheck HEAD failed, PUT 2xx stands")
                }
                if (headOk && uploadHeadNeedsContentVerify(headDeclared, tempFile.length())) {
                    val localHash = tempFile.inputStream().use {
                        sha256Stream(it, UserDictManager.MAX_DICT_FILE_BYTES)
                    }
                    when (uploadContentVerdict(localHash) { fetchRemoteDictHash(fileName) }) {
                        UploadContentVerdict.MATCH -> Timber.w(
                            "Upload recheck HEAD length %s unreliable, content hash matches",
                            headDeclared,
                        )
                        UploadContentVerdict.MISMATCH -> throw IllegalStateException(
                            "上传后复核长度不符（本地 ${tempFile.length()}，远端 ${headDeclared ?: "未知"}）"
                        )
                        UploadContentVerdict.UNKNOWN -> Timber.w(
                            "Upload recheck content verify unknown, PUT 2xx stands"
                        )
                    }
                }
                // 原生快照上传：同步根/<本机标识>/<词典>.userdb.txt，
                // 电脑端原生同步据此自动合并。失败即本次上传失败
                // （文本已传、快照未传，下轮同步补齐），不静默报成功。
                uploadNativeSnapshot(session, dictName)
                UserDictPrefs.setLastUploadTime(fileName, System.currentTimeMillis())
                Timber.i("User dict '$dictName' uploaded: $exportedCount entries")
                exportedCount
            } finally {
                tempFile.delete()
            }
        }
    }

    /** 服务器上的一个条目：文件或子目录 */
    data class RemoteEntry(val name: String, val isDirectory: Boolean)

    /**
     * 对同步目录做 PROPFIND，返回原始 XML。
     * 必须在后台线程调用。
     */
    private suspend fun propfindDirXml(): String = withContext(Dispatchers.IO) {
        checkConfigured()
        val body = """
            <?xml version="1.0" encoding="utf-8"?>
            <d:propfind xmlns:d="DAV:"><d:prop><d:displayname/><d:resourcetype/></d:prop></d:propfind>
        """.trimIndent().toRequestBody("application/xml; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url("${UserDictPrefs.syncDirUrl()}/")
            .header("Authorization", authHeader())
            .header("Depth", "1")
            .method("PROPFIND", body)
            .build()
        executeUse(request) { response ->
            when {
                response.isSuccessful -> readPropfindBody(response)
                response.code == 404 ->
                    throw WebDavHttpException(404, "同步目录不存在，请检查同步路径是否填写正确")
                response.code == 403 ->
                    throw WebDavHttpException(
                        403,
                        "无权访问同步目录（HTTP 403），请检查同步路径是否存在、账号是否有权限" +
                            errorDetail(response).takeIf { it.isNotEmpty() }?.let { "：$it" }.orEmpty(),
                    )
                else -> throw httpError("列出服务器文件", response.code, errorDetail(response))
            }
        }
    }

    /**
     * 列出同步目录下的备份文件（排除目录自身和子目录）。
     *
     * 用于手动选择下载文件：四端词典名已统一 wanxiang，同步根下
     * 可能有多本词典的文本与快照，下载时先列出让用户选择。
     * 必须在后台线程调用。
     */
    suspend fun listRemoteFiles(): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            parseRemoteEntries(propfindDirXml())
                .filter { !it.isDirectory }
                .map { it.name }
                // 删除词表是同步内部文件，不作为可下载词典展示
                .filter { it != DELETED_WORDS_FILE }
                .distinct()
                .sortedWith(
                    compareBy(
                        {
                            !(
                                it.endsWith(".userdict.txt") ||
                                    it.endsWith(".userdb.txt", ignoreCase = true)
                                )
                        },
                        { it },
                    ),
                )
                .toList()
        }
    }

    private val hrefRegex =
        Regex("<(?:\\w+:)?href>(.*?)</(?:\\w+:)?href>", RegexOption.IGNORE_CASE)

    private val responseRegex =
        Regex(
            "<(?:\\w+:)?response>(.*?)</(?:\\w+:)?response>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )

    private val collectionRegex =
        Regex("<(?:\\w+:)?collection\\s*/>", RegexOption.IGNORE_CASE)

    /**
     * 解析 PROPFIND 结果，逐个 response 判断是文件还是目录。
     * 目录自身（坚果云有时不带末尾斜杠）和子目录都会被标记为 isDirectory，
     * 避免把它们当成文件去 GET（坚果云会回 403 Can not download collection）。
     */
    private fun parseRemoteEntries(xml: String): List<RemoteEntry> {
        val dirPath = runCatching { URI(UserDictPrefs.syncDirUrl()).path }.getOrDefault("").trimEnd('/')
        return responseRegex.findAll(xml)
            .mapNotNull { match ->
                val content = match.groupValues[1]
                val href = hrefRegex.find(content)?.groupValues?.get(1)?.trim()
                    ?: return@mapNotNull null
                val decoded = decodeHrefStrict(unescapeXmlEntities(href))
                    ?: return@mapNotNull null
                val path = hrefPath(decoded).trimEnd('/')
                if (path.isEmpty()) return@mapNotNull null
                val isSelf = path == dirPath
                val isCollection = isSelf || collectionRegex.containsMatchIn(content)
                val name = path.substringAfterLast("/")
                if (name.isEmpty() || !isSafeEntryName(name)) {
                    return@mapNotNull null
                }
                RemoteEntry(name, isCollection)
            }
            .distinct()
            .take(MAX_PROPFIND_ENTRIES)
            .toList()
    }

    /** 取 href 的 path 部分（兼容绝对 URL 和绝对路径两种形式，去掉 query） */
    private fun hrefPath(href: String): String {
        val noQuery = href.substringBefore("?")
        return if (noQuery.contains("://")) {
            runCatching { URI(noQuery).path }.getOrDefault(noQuery)
        } else {
            noQuery
        }
    }

    /** 百分号解码（按 UTF-8 字节还原，空格保持为 %20 解码，不把 + 当空格） */
    private fun decodeHref(href: String): String = decodeHrefImpl(href)

    /** 严格解码：非法百分号序列／非法 UTF-8 返回 null，条目丢弃不改名。 */
    private fun decodeHrefStrict(href: String): String? =
        decodeHrefStrictImpl(href)

    /**
     * 把 Rime 原生同步快照（`<词典>.userdb.txt`）转置为导入接口要的列序。
     *
     * Rime 原生导出的列序为「码⇥词⇥权重」（码列末尾还带一个空格，是 Rime 内部 key
     * 格式）；但也存在「词⇥码⇥权重」的文件。这里按内容特征自动检测列序
     * （码列应为纯拼音字母，词列应含 CJK 汉字），避免列错位导致导入成功却查不到词。
     * 列序按行判定：同一文件可混合码在前行与词在前行（如远端 userdict 文件），
     * 每行按自己的列序解析，无法判定的行沿用文件级投票结果作兜底。
     * 导入接口（UserDictManager::Import）要的是「词⇥码⇥权重」。
     * `#` 开头的注释行原样保留，读取时会被跳过。
     */
    /**
     * 判定 .userdb.txt 的列序（E-L3，纯函数，供单测）：全文件特征行
     * 投票，多数行第一列像拼音且第二列含汉字 → 「码在前」。旧实现
     * 200 票即停采，文件前部特征行不足或前后列序不一致时，整文件
     * 按错误列序转置导入；现全量采样、多数为准。平票或无特征行时
     * 默认 Rime 原生「码在前」——此时文件本身无法判定列序，沿用旧默认口径。
     */
    /**
     * 列序投票（全量采样）：返回（码在前票数，词在前票数）。
     * 供 [decideUserDbColumnOrder] 与快照内容判定共用。
     */
    internal fun countColumnOrderVotes(text: String): Pair<Int, Int> =
        countColumnOrderVotes(text.lineSequence())

    /**
     * 列序投票（流式版）：逐行吃 [lines]，不整段入内存——下载
     * 文件上限 64MB，整段读＋转 String＋StringBuilder 转换的
     * 峰值数百 MB，是 largeHeap 的主因；流式两趟（投票一趟、
     * 转换一趟）峰值只剩单行。
     */
    internal fun countColumnOrderVotes(lines: Sequence<String>): Pair<Int, Int> {
        var codeFirstVotes = 0
        var phraseFirstVotes = 0
        lines.forEach { raw ->
            val line = raw.trimEnd()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            val cols = line.split('\t')
            if (cols.size < 2) return@forEach
            val a = cols[0].trim()
            val b = cols[1].trim()
            if (a.isEmpty() || b.isEmpty()) return@forEach
            // 投票前先去声调：电脑端编码可能是带声调的（如 "chen yào"）
            val aNorm = stripPinyinTones(a)
            val bNorm = stripPinyinTones(b)
            if (isPinyinCode(aNorm) && containsCjk(b)) codeFirstVotes++
            else if (containsCjk(a) && isPinyinCode(bNorm)) phraseFirstVotes++
        }
        return codeFirstVotes to phraseFirstVotes
    }

    internal fun decideUserDbColumnOrder(text: String): Boolean {
        val (codeFirstVotes, phraseFirstVotes) = countColumnOrderVotes(text)
        // 平票或无特征行时默认 Rime 原生「码在前」，与之前行为一致
        val codeFirst = codeFirstVotes >= phraseFirstVotes
        Timber.i("userdb snapshot column order: codeFirst=$codeFirst " +
                "(votes code-first=$codeFirstVotes, phrase-first=$phraseFirstVotes)")
        return codeFirst
    }

    /**
     * 按内容判定是否快照：只有码在前票数实打实多于词在前票数才算。
     * 平票或无特征行不算（不能把无法判定的词在前文件误转置），与
     * [decideUserDbColumnOrder] 的平票默认「码在前」不同。
     */
    internal fun isSnapshotContent(text: String): Boolean {
        val (codeFirstVotes, phraseFirstVotes) = countColumnOrderVotes(text)
        return codeFirstVotes > phraseFirstVotes && codeFirstVotes > 0
    }

    /** 快照内容判定（流式版）：逐行投票，不整段入内存。 */
    internal fun isSnapshotContentFile(file: File): Boolean {
        val (codeFirstVotes, phraseFirstVotes) = file.bufferedReader(Charsets.UTF_8).use {
            countColumnOrderVotes(it.lineSequence())
        }
        return codeFirstVotes > phraseFirstVotes && codeFirstVotes > 0
    }

    /**
     * 逐行转置（纯函数）：返回转换后的行（不带换行），null 表示
     * 该行跳过。空行／注释行原样返回（trimEnd 后）。
     * [codeFirst] 是文件级投票结果，只作无法判定行的兜底。
     */
    internal fun convertSnapshotLine(raw: String, codeFirst: Boolean): String? {
        val line = raw.trimEnd()
        if (line.isEmpty() || line.startsWith("#")) return line
        val cols = line.split('\t')
        if (cols.size < 2) return null
        val first = cols[0].trim()
        val second = cols[1].trim()
        if (first.isEmpty() || second.isEmpty()) return null
        // 按行判断列序：同一文件可混合码在前行（快照格式）与词在前行
        // （userdict 格式），整文件一票定列序会把少数派整批错转置
        // （诊断 jime-diag-20261118-190538：20484 行词在前被错成码在前，
        // 校验按 BAD_CODE 跳过 → 停 PUT 守卫中止上传）。第一列像拼音且
        // 第二列含汉字 → 这行码在前，转置；第一列含汉字且第二列像拼音 →
        // 这行词在前，原样保留；无法判定 → 沿用文件级判定（与旧行为一致）。
        // 与列序投票同口径：判定前先去声调。
        val firstNorm = stripPinyinTones(first)
        val secondNorm = stripPinyinTones(second)
        val lineCodeFirst = when {
            isPinyinCode(firstNorm) && containsCjk(second) -> true
            containsCjk(first) && isPinyinCode(secondNorm) -> false
            else -> codeFirst
        }
        val phrase = if (lineCodeFirst) second else first
        // 编码保留声调：Base 词典音节带调，librime 查询用带调音节
        // 拼键，剥成无调就是查不到的死键（2027-01-01 恒健达根因；
        // 旧口径「与手机端无声调查询对齐」是 Lite 时代的，已撤销）。
        // 无调行在下载导入前由 ToneCodeConverter 按字表转带调。
        val code = if (lineCodeFirst) first else second
        val out = StringBuilder()
        out.append(phrase).append('\t').append(code)
        // 快照权重是 "c=<次数> d=<...> t=<...>"，不是整数：原样带过去
        // 会被合并校验按 BAD_WEIGHT 整行跳过（诊断里 23413 行就是
        // 这么丢的）。取 c= 的次数作整数权重（使用次数即排序权重）；
        // 整数权重原样保留；既无 c= 又不是整数时去掉权重列（导入用
        // 默认权重），不让整行被跳过。
        val weight = cols.getOrNull(2)?.trim().orEmpty()
        val intWeight = weight.toIntOrNull() ?: snapshotCount(weight)
        if (weight.isNotEmpty() && intWeight != null) out.append('\t').append(intWeight)
        return out.toString()
    }

    /**
     * 快照转置（流式版）：两趟逐行——第一趟投票定文件级列序，
     * 第二趟逐行转换写 [output]。峰值内存单行量级，不再整段
     * readBytes＋UTF-16 String＋StringBuilder（64MB 文件峰值
     * 数百 MB）。与旧整段版的唯一差异：文件以换行结尾时旧版
     * lineSequence 多出一个空行段、回写多一个空行；流式版不
     * 产这个空行（导入侧空行本就跳过，无语义差）。
     */
    internal fun convertUserDbSnapshotFile(input: File, output: File) {
        val (codeFirstVotes, phraseFirstVotes) =
            input.bufferedReader(Charsets.UTF_8).use {
                countColumnOrderVotes(it.lineSequence())
            }
        val codeFirst = codeFirstVotes >= phraseFirstVotes
        Timber.i("userdb snapshot column order: codeFirst=$codeFirst " +
                "(votes code-first=$codeFirstVotes, phrase-first=$phraseFirstVotes)")
        input.bufferedReader(Charsets.UTF_8).use { reader ->
            output.bufferedWriter(Charsets.UTF_8).use { writer ->
                var firstLine = true
                reader.lineSequence().forEach { raw ->
                    var line = raw
                    if (firstLine) {
                        firstLine = false
                        if (line.startsWith("\uFEFF")) line = line.substring(1)
                    }
                    convertSnapshotLine(line, codeFirst)?.let { converted ->
                        writer.write(converted)
                        writer.write("\n")
                    }
                }
            }
        }
    }

    /** 就地转置：转到同目录临时文件再替换原文件（rename 失败时流式拷贝回）。 */
    internal fun convertUserDbSnapshotInPlace(file: File) {
        val converted = File(file.parentFile, file.name + ".converted")
        try {
            convertUserDbSnapshotFile(file, converted)
            if (!converted.renameTo(file)) {
                converted.inputStream().use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
                converted.delete()
            }
        } catch (e: Exception) {
            converted.delete()
            throw e
        }
    }

    /**
     * 词在前文件的快照权重归一化（纯函数）：`词⇥码⇥c=<次数> d=… t=…`
     * 转 `词⇥码⇥<次数>`，列序不动。根目录 .userdict.txt 可能带
     * 快照权重（2027-01-01 诊断：en.userdict.txt 80/83 行全被
     * 校验按 BAD_WEIGHT 跳过、en 同步空转），它不是码在前快照、
     * 不走转置，权重不归一化就整本丢。整数权重与无权重行原样。
     */
    internal fun convertSnapshotWeightLine(raw: String): String {
        val line = raw.trimEnd()
        if (line.isEmpty() || line.startsWith("#")) return line
        val cols = line.split('\t')
        if (cols.size != 3) return line
        val weight = cols[2].trim()
        if (weight.toIntOrNull() != null) return line
        val count = snapshotCount(weight) ?: return line
        return cols[0] + "\t" + cols[1].trim() + "\t" + count
    }

    /** 就地权重归一化：流式逐行，转到临时文件再替换原文件。 */
    internal fun convertSnapshotWeightsInPlace(file: File) {
        val converted = File(file.parentFile, file.name + ".weights")
        try {
            file.bufferedReader(Charsets.UTF_8).use { reader ->
                converted.bufferedWriter(Charsets.UTF_8).use { writer ->
                    reader.lineSequence().forEach { raw ->
                        writer.write(convertSnapshotWeightLine(raw))
                        writer.write("\n")
                    }
                }
            }
            if (!converted.renameTo(file)) {
                converted.inputStream().use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
                converted.delete()
            }
        } catch (e: Exception) {
            converted.delete()
            throw e
        }
    }

    /** 快照权重 "c=<次数> d=<...> t=<...>" 里的次数；没有可解析的 c= 返回 null。 */
    private fun snapshotCount(weight: String): Int? {
        for (token in weight.split(' ', '\t')) {
            if (token.startsWith("c=")) {
                token.substring(2).toIntOrNull()?.let { return it }
            }
        }
        return null
    }

    /** 是否像拼音编码：仅含小写字母和空格（如 "chen yao"）。 */
    private fun isPinyinCode(s: String): Boolean =
        s.isNotEmpty() && s.all { it in 'a'..'z' || it == ' ' }

    /** 是否包含 CJK 汉字（基本区 + 扩展 A 区）。 */
    private fun containsCjk(s: String): Boolean =
        s.any { it in '㐀'..'䶿' || it in '一'..'鿿' }

    /**
     * 去掉拼音里的声调符号：`yào` → `yao`。
     *
     * 有些电脑端方案（如万象的某个拼音）的用户词编码是带声调的
     * （`chen yào`），而手机端查询用的是无声调编码（`chen yao`），
     * 不归一化会导致导入的词永远查不到。ü 按 Rime 习惯转为 v。
     */
    private fun stripPinyinTones(s: String): String {
        if (s.isEmpty()) return s
        // 先处理 ü：按 Rime 习惯转为 v（NFD 会把它拆成 u + 分音符，之后就分不清了）
        val pre = s.replace('ü', 'v').replace('Ü', 'V')
            .replace('ǖ', 'v').replace('ǘ', 'v').replace('ǚ', 'v').replace('ǜ', 'v')
        val decomposed = Normalizer.normalize(pre, Normalizer.Form.NFD)
        val sb = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            // 去掉组合用变音符号（U+0300–U+036F），即声调符号
            if (ch !in '̀'..'ͯ') sb.append(ch)
        }
        return sb.toString()
    }

    /**
     * 从 WebDAV 服务器下载指定的词典文件并合并导入本地词典，返回导入的词条数。
     *
     * @param dictName 本地词典名（导入目标）
     * @param remoteFile 服务器上的文件名，默认与本地词典同名；跨设备词典名不同
     *   （如电脑端 wanxiang.userdict.txt）时可指定别的文件名
     * 必须在后台线程调用（内部会短暂重启 Rime）。
     *
     * 同时支持 Rime 原生同步快照 `<词典>.userdb.txt`（电脑端同步目录
     * `<同步路径>/<电脑名>/` 下的文件，列序为「码⇥词⇥权重」）：
     * 下载后先转置为「词⇥码⇥权重」再合并导入，可跨词典名导入。
     */
    suspend fun download(
        dictName: String,
        session: RimeSession,
        remoteFile: String = remoteFileName(dictName),
    ): Result<Int> = syncMutex.withLock {
        runCatchingCancellable { ensureBaseMerge(session) }
            .onFailure { Timber.w(it, "base merge failed, retry next sync") }
        downloadLocked(dictName, session, remoteFile).map { it.count }
    }

    /**
     * 下载合并结果：导出的词条数加刚下载的远端裸字节哈希。
     * 哈希用于上传前复读比较（远端变没变），转换（.userdb.txt
     * 转置）不改哈希口径，比较的是远端文件本身。
     * [merge] 带跳过明细：上传路径把非损坏跳过行原文回写远端
     * （见 [appendPreservedSkippedLines]），不得只取条数丢弃。
     */
    private data class DownloadedDict(
        val count: Int,
        val snapshotHash: String,
        val merge: UserDictMergeSafety.MergeResult,
    )

    private suspend fun downloadLocked(
        dictName: String,
        session: RimeSession,
        remoteFile: String = remoteFileName(dictName),
        preserveSkippedLines: Boolean = false,
    ): Result<DownloadedDict> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            checkConfigured()
            // 下载侧黑名单：非法词典名/远端文件名直接拒绝（不拼远端路径）。
            require(isSafeDictName(dictName)) { "词典名非法，拒绝下载" }
            require(isSafeRemoteFile(remoteFile)) { "远端文件名非法，拒绝下载" }
            val sameName = remoteFile == remoteFileName(dictName)
            // 下载成败只由 GET 与合并导入决定（第十八批口径）：
            // 直接 GET，不再有 PROPFIND 前后观察与补查记账（清点
            // S1 定论）；远端不存在、网络/认证错误等真失败由 GET
            // 本身的错误口径报出。
            val tempFile = File(appContext.cacheDir, "webdav-download-${dictName}-${System.nanoTime()}.txt")
            try {
                val request = Request.Builder()
                    .url(remoteUrl(remoteFile))
                    .header("Authorization", authHeader())
                    // 显式声明不接受压缩：与 OkHttp 默认的透明 gzip
                    // 解压口径保持一致的裸字节落盘，避免个别服务器
                    // 对 gzip 请求回不同的内容表示
                    .header("Accept-Encoding", "identity")
                    .get()
                    .build()
                executeUse(request) { response ->
                    if (response.code == 404) {
                        throw WebDavHttpException(404, "同步目录下没有该备份文件")
                    }
                    if (!response.isSuccessful) {
                        throw httpError("下载", response.code, errorDetail(response))
                    }
                    val body = response.body ?: throw IllegalStateException("下载内容为空")
                    if (body.contentLength() == 0L) {
                        throw IllegalStateException("下载的文件为空")
                    }
                    // 大小上限：服务器配错/被替换成大文件时不能把磁盘和内存撑爆。
                    // 先看声明长度，流式拷贝时再按实际上限截断（防无长度/谎报长度）
                    if (body.contentLength() > UserDictManager.MAX_DICT_FILE_BYTES) {
                        throw IllegalStateException("远端文件过大，拒绝下载")
                    }
                    tempFile.outputStream().use { out ->
                        ThrottledInputStream(
                            body.byteStream(), SYNC_DOWNLOAD_BYTES_PER_SECOND,
                        ).copyToWithLimit(out, UserDictManager.MAX_DICT_FILE_BYTES)
                    }
                }
                // 复读比较的基准：刚下载的远端裸字节哈希（转换前，
                // 转换只改本地导入形态，不改“远端变没变”的判断）。
                // 流式哈希，不整段进内存。
                val snapshotHash = tempFile.inputStream().use {
                    sha256Stream(it, UserDictManager.MAX_DICT_FILE_BYTES)
                }
                // Rime 原生同步快照列序为「码⇥词⇥权重」，先转置为
                // 「词⇥码⇥权重」再走合并导入。快照按内容认，不只看
                // 文件名：.userdict.txt 也可能是快照内容（如
                // wanxiang_lite.userdict.txt），只看 .userdb.txt 后缀
                // 会漏转，之后整批校验按列序整批拒绝（上传失败）或
                // 行级全跳过（下载 0 条）。 .userdb.txt 保持原有行为
                // （恒转置，列序由转置内投票定）。
                // 流式判定＋流式转置：不整段入内存（见
                // convertUserDbSnapshotFile），largeHeap 已删。
                if (remoteFile.endsWith(".userdb.txt", ignoreCase = true) ||
                    isSnapshotContentFile(tempFile)
                ) {
                    convertUserDbSnapshotInPlace(tempFile)
                } else {
                    // 词在前文件也可能带快照权重 c=…，不归一化整本被跳。
                    convertSnapshotWeightsInPlace(tempFile)
                }
                convertUntonedCodesForBase(dictName, tempFile)
                // 合并安全流程（UserDictMergeSafety）：批级问题（格式/
                // 词典归属/列序）不合格整批不写；行级问题只跳过该行、
                // 其余照常导入并报告行号；空文件是“无词可合”，直接跳过。
                // 合并前导出当前词库存 before-merge.json 安全副本 →
                // 批内同词条取较大权重去重后导入。负权重行是 librime
                // 的删除标记，跳过该行、绝不经此处进入词库（只允许
                // 用户确认的“恢复合并前备份”流程内部产生删除标记行）。
                // 导入仍是合并操作：只增不减，不会删除本地已有词；
                // 热导入直接写运行中引擎的词库，导入后立即生效，无需重启
                // 大文件分批导入，避免整段独占引擎线程导致同步期间按键卡顿
                val merge = UserDictMergeSafety.mergeValidatedBatch(
                    dictName = dictName,
                    batchFile = tempFile,
                    batchLabel = remoteFile,
                    filesDir = appContext.filesDir,
                    cacheDir = appContext.cacheDir,
                    allowEmpty = true,
                    preserveSkippedLines = preserveSkippedLines,
                    exportCurrent = { tmp ->
                        session.runOnReady { exportUserDictLive(dictName, tmp.absolutePath) }
                    },
                    importFile = { file ->
                        session.runOnReady {
                            UserDictManager.importUserDictInChunks(file) { chunk ->
                                importUserDictLive(dictName, chunk.absolutePath)
                            }
                        }
                    },
                )
                // 任意下载合并成功都记一笔显示时间（含跨词典下载，
                // 它不建 per-file 基准，但「上次下载」应更新；仅显示）
                UserDictPrefs.noteAnyDownload(System.currentTimeMillis())
                // 删除词表随词典同步一起走（并集合并，失败不影响词
                // 典下载结果）：它有自己的一套 GET→合并→PUT，保证
                // 远端删除事件每轮下载都被同步到
                runCatchingCancellable { syncDeletedWords() }
                    .onFailure { Timber.w(it, "Deleted words sync failed") }
                // 同名下载记一笔该文件的下载时刻（仅显示用）
                if (sameName) {
                    UserDictPrefs.setLastDownloadTime(remoteFile, System.currentTimeMillis())
                }
                Timber.i("User dict '$dictName' downloaded and imported: ${merge.importedCount} entries")
                DownloadedDict(merge.importedCount, snapshotHash, merge)
            } finally {
                tempFile.delete()
            }
        }
    }

    /** 删除词表在服务器上的文件名（全设备共用一份，与具体词典无关） */
    const val DELETED_WORDS_FILE = "jime_deleted_words.txt"

    /** 删除词表大小上限（4MB 约可存数十万条删除词，远超实际用量） */
    private const val DELETED_WORDS_MAX_BYTES = 4L * 1024 * 1024

    /**
     * 同步长按删除词表：逐词按时间戳合并（见 DeletedWordsStore 的记录格式）。
     *
     * 删除与恢复都是带时间戳的事件、逐词取较新状态；旧格式远端文件
     * （每行一个词）按「已删、时间 0」兼容读取，下次 PUT 自动升级为新格式。
     * GET 远端 → 合并应用到本地 → 合并结果与远端不同才 PUT 回。PUT
     * 无条件裸发、不带前置条件（远端不存在时带 If-None-Match 新建
     * 限定，412 时重走一次合并）。第二十批起与词典上传同口径：原「无并发
     * 保护即中止本次 PUT」的守卫已删除——第十九批把弱 ETag 置空
     * 后，弱 ETag 服务器上只要远端删词文件已存在守卫就恒触发，
     * 删词事件永远同步不出去且无任何提示（清点第 3 路坐实）。删
     * 词失败只经调用方 runCatching 记日志，不影响用户可见的同步
     * 成败。
     * 必须在后台线程调用；失败抛异常由调用方决定是否忽略。
     */
    private suspend fun syncDeletedWords(retried: Boolean = false) {
        val store = com.jobeen.ime.data.manager.DeletedWordsStore
        var remoteExists = false
        val remote = mutableMapOf<String, com.jobeen.ime.data.manager.DeletedWordEntry>()
        val getRequest = Request.Builder()
            .url(remoteUrl(DELETED_WORDS_FILE))
            .header("Authorization", authHeader())
            // 同 downloadLocked：不接受压缩，保证裸字节落盘口径一致
            .header("Accept-Encoding", "identity")
            .get()
            .build()
        executeUse(getRequest) { response ->
            when {
                response.code == 404 -> Unit // 远端还没有这份文件，按空集处理
                !response.isSuccessful ->
                    throw httpError("下载删除词表", response.code, errorDetail(response))
                else -> {
                    remoteExists = true
                    // 本链 PUT 自第二十批收尾起无条件裸发，不再捕获
                    // GET 的 ETag / 修改时间作前置条件（见下方 PUT 处）
                    // 删除词表是每行一条记录的小文件，设上限防止异常内容撑爆内存
                    val bytes = java.io.ByteArrayOutputStream().use { out ->
                        response.body?.byteStream()
                            ?.copyToWithLimit(out, DELETED_WORDS_MAX_BYTES)
                        out.toByteArray()
                    }
                    String(bytes, Charsets.UTF_8).lineSequence().forEach { line ->
                        com.jobeen.ime.data.manager.decodeDeletedWordEntry(line)
                            ?.let { (word, entry) -> remote[word] = entry }
                    }
                }
            }
        }
        // 合并对着当前本地状态在存储锁内完成：网络往返期间用户的新
        // 增删除/恢复直接参与本次合并，不会被旧快照的合并结果整表
        // 覆盖吞掉（旧实现先取快照、往返后整表回写，窗口内的修改
        // 永久丢失）
        val merged = store.applyRemoteMerge(remote)
        if (merged != remote) {
            val content = merged.entries
                .sortedBy { it.key }
                .mapNotNull { (word, entry) ->
                    com.jobeen.ime.data.manager.encodeDeletedWordEntry(word, entry)
                }
                .joinToString("\n", postfix = "\n")
            val putBuilder = Request.Builder()
                .url(remoteUrl(DELETED_WORDS_FILE))
                .header("Authorization", authHeader())
                .put(content.toRequestBody(textPlain))
            // 无条件裸 PUT，不带任何前置条件（与词典上传同口
            // 径，第二十批收尾）：原「无 If-Match 即中止本次
            // PUT」的守卫已于第二十批删除（见函数头注释），残
            // 留的前置条件附加一并去除——坚果云上弱 ETag 被置
            // 空后只剩日期条件 If-Unmodified-Since，与词典上传
            // 同一 412 风险，且本链失败仅记日志、不可见。逐词
            // 时间戳合并本身即防丢的实际机制，GET 之后的并发
            // 写入至多在下轮同步再合并。
            if (!remoteExists) {
                // 远端文件尚不存在（首次同步）：只允许"不存在才创建"，防止两台
                // 设备同时首同步时后写者无条件覆盖先写者的结果
                putBuilder.header("If-None-Match", "*")
            }
            executeUse(putBuilder.build()) { response ->
                if (response.code == 412 && !retried) {
                    // 远端刚被其他设备改动（或抢先创建）：重走一次合并即收敛
                    syncDeletedWords(retried = true)
                    return
                }
                if (!response.isSuccessful) {
                    throw httpError("上传删除词表", response.code, errorDetail(response))
                }
            }
        }
        Timber.i("Deleted words synced: remote=${remote.size}, merged=${merged.size}")
    }

    /**
     * 连接测试四合一（2026-10-28 截图 6 项）：按顺序判四步——
     * 可达（无凭证 HEAD 有任何 HTTP 响应即算可达）→ TLS（HTTPS
     * 握手异常即 TLS 失败；明文 HTTP 无 TLS 可验，算通过）→
     * 凭证（PROPFIND 401 即凭证无效）→ 远端根（PROPFIND 207/200
     * 且可解析即通过；404 = 根不存在、403 = 无权限、其它码同列）。
     * 步骤 1 不发凭证；失败步只记元数据（步名 + 状态码 + 异常类名），
     * 不记地址、响应正文与凭证。调用方仍用 [testConnection]。
     */
    suspend fun testConnectionDetailed(): ConnectionTestResult =
        withContext(Dispatchers.IO) {
            // 配置门：缺用户名/口令归凭证步；其余配置非法归可达步。
            if (UserDictPrefs.username.isBlank() || UserDictPrefs.password.isEmpty()) {
                return@withContext ConnectionTestResult(
                    reachable = false, tlsOk = false, authOk = false, rootOk = false,
                    failedStep = ConnectionStep.AUTH, httpCode = null,
                    errorClass = "IllegalArgumentException", entries = null,
                )
            }
            try {
                checkConfigured()
            } catch (e: Exception) {
                return@withContext ConnectionTestResult(
                    reachable = false, tlsOk = false, authOk = false, rootOk = false,
                    failedStep = ConnectionStep.REACHABLE, httpCode = null,
                    errorClass = e.javaClass.simpleName, entries = null,
                )
            }
            // 步骤 1：无凭证 HEAD——任何 HTTP 响应都算可达 + TLS 通过。
            val headRequest = Request.Builder()
                .url(UserDictPrefs.syncDirUrl())
                .head()
                .build()
            try {
                executeUse(headRequest) { /* 响应本身即证明 */ }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SSLException) {
                return@withContext ConnectionTestResult(
                    reachable = true, tlsOk = false, authOk = false, rootOk = false,
                    failedStep = ConnectionStep.TLS, httpCode = null,
                    errorClass = e.javaClass.simpleName, entries = null,
                )
            } catch (e: IOException) {
                return@withContext ConnectionTestResult(
                    reachable = false, tlsOk = false, authOk = false, rootOk = false,
                    failedStep = ConnectionStep.REACHABLE, httpCode = null,
                    errorClass = e.javaClass.simpleName, entries = null,
                )
            }
            // 步骤 2：带凭证 PROPFIND——401 归凭证步，其余失败归远端根步。
            val entries = try {
                parseRemoteEntries(propfindDirXml())
            } catch (e: CancellationException) {
                throw e
            } catch (e: WebDavHttpException) {
                val step = if (e.httpCode == 401) {
                    ConnectionStep.AUTH
                } else {
                    ConnectionStep.ROOT
                }
                return@withContext ConnectionTestResult(
                    reachable = true, tlsOk = true,
                    authOk = step != ConnectionStep.AUTH, rootOk = false,
                    failedStep = step, httpCode = e.httpCode,
                    errorClass = e.javaClass.simpleName, entries = null,
                )
            } catch (e: SSLException) {
                return@withContext ConnectionTestResult(
                    reachable = true, tlsOk = false, authOk = false, rootOk = false,
                    failedStep = ConnectionStep.TLS, httpCode = null,
                    errorClass = e.javaClass.simpleName, entries = null,
                )
            } catch (e: IOException) {
                return@withContext ConnectionTestResult(
                    reachable = false, tlsOk = false, authOk = false, rootOk = false,
                    failedStep = ConnectionStep.REACHABLE, httpCode = null,
                    errorClass = e.javaClass.simpleName, entries = null,
                )
            } catch (e: Exception) {
                return@withContext ConnectionTestResult(
                    reachable = true, tlsOk = true, authOk = true, rootOk = false,
                    failedStep = ConnectionStep.ROOT, httpCode = null,
                    errorClass = e.javaClass.simpleName, entries = null,
                )
            }
            ConnectionTestResult(
                reachable = true, tlsOk = true, authOk = true, rootOk = true,
                failedStep = null, httpCode = null, errorClass = null, entries = entries,
            )
        }

    /**
     * 测试连接：对同步目录做 PROPFIND，返回目录内的所有条目（文件和子目录）。
     * 内部走四合一（见 [testConnectionDetailed]），失败时异常信息点名
     * 失败步（+ 状态码 + 异常类名），失败记一条诊断日志（元数据）。
     * 必须在后台线程调用。
     */
    suspend fun testConnection(): Result<List<RemoteEntry>> = withContext(Dispatchers.IO) {
        val detailed = testConnectionDetailed()
        if (detailed.rootOk && detailed.entries != null) {
            Result.success(detailed.entries)
        } else {
            val stepName = when (detailed.failedStep) {
                ConnectionStep.REACHABLE -> "服务器不可达"
                ConnectionStep.TLS -> "TLS 握手失败"
                ConnectionStep.AUTH -> "凭证无效"
                ConnectionStep.ROOT -> "远端根目录不可用"
                null -> "连接测试失败"
            }
            val code = detailed.httpCode?.let { "（HTTP $it）" }.orEmpty()
            val err = detailed.errorClass?.let { "（$it）" }.orEmpty()
            DiagLog.w(
                "webdav", "connection_test_failed",
                mapOf(
                    "step" to (detailed.failedStep?.name ?: "unknown"),
                    "httpCode" to (detailed.httpCode?.toString() ?: ""),
                    "error" to (detailed.errorClass ?: ""),
                ),
            )
            Result.failure(
                WebDavHttpException(
                    detailed.httpCode ?: 0, "连接测试失败：$stepName$code$err",
                ),
            )
        }
    }

    // ---- 方案目录同步（RIME 页 / FAB 同步共用，与词典合并同步并存） ----
    //
    // 口径（多目录模型）：同步全部方案目录，不只当前目录；远端根 =
    // 已配置的同步目录 + schemes/，内按目录名分层
    // （schemes/<目录名>/<方案文件>）。切换当前目录不改变同步范围；
    // 上传与下载走同一 schemes/ 布局，只增量、不删对端任何文件
    // （远端已删的文件本地仍保留；本地独有文件也不被下载覆盖）。
    // 用户词典页原有的词库合并上传/下载保持不动（那是另一条线：同步根目录下的 <词典>.userdict.txt）。
    //
    // 文件集合：各方案目录下全部文件，除外——
    // - build/（部署输出，部署可再生）
    // - *.userdb/（运行中 LevelDB，见下）
    // - installation.yaml（本机安装标识）
    // - *.gram（语法模型，可经更新通道重下）
    // - scheme-archive/（已去掉的归档功能残留目录，不复活）
    // - *.lock / *.log / *.tmp（临时文件）
    // - *.userdict.txt（词典文本由词库阶段专管，不走文件同步）
    // 词库处理（选定：导出后同步，不停引擎快照）：运行中 LevelDB 不能
    // 直接按文件同步（句柄打开、文件随时变，拷出来也可能是不一致快照），
    // 停引擎快照又会打断打字。故词库内容以热导出文本形式同步：每本词典
    // 先 GET 远端文本合并导入（404 = 首次上传，跳过；其他失败中止整次
    // 同步，防没合并就覆盖丢词），再热导出 PUT；导入导出全走运行中引擎
    // 的句柄，无需停引擎。代价与词典合并同步相同：LevelDB 内部元数据
    // （精确 dee 历史）不随文本走，词/码/权重本身完整。
    /** 远端当前目录文件夹的完整 URL（显示用，与同步用同一构成）。 */
    fun dirSyncRemoteUrl(context: android.content.Context): String {
        val dir = com.jobeen.ime.data.manager.SchemeDirs.currentDirName(context)
        val encodedDir = URLEncoder.encode(dir, Charsets.UTF_8.name()).replace("+", "%20")
        return "${UserDictPrefs.syncDirUrl()}/${RimeSyncPrefs.syncFolderUuid(context)}/$encodedDir"
    }

    private fun dirUrl(base: String, rel: String): String {
        val encoded = rel.split("/").joinToString("/") {
            URLEncoder.encode(it, Charsets.UTF_8.name()).replace("+", "%20")
        }
        return "$base/$encoded"
    }

    internal data class DirEntry(
        val relPath: String,
        val isDirectory: Boolean,
        val lastModifiedMs: Long?,
    )

    private val lastModifiedRegex =
        Regex("<(?:\\w+:)?getlastmodified>(.*?)</(?:\\w+:)?getlastmodified>",
            RegexOption.IGNORE_CASE)
    private val rfc1123Format =
        SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US)
    private val iso8601Format =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)

    private fun parseLastModified(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        return runCatching { rfc1123Format.parse(raw.trim())?.time }
            .getOrNull()
            ?: runCatching { iso8601Format.parse(raw.trim())?.time }.getOrNull()
    }

    private suspend fun propfindDirEntries(dirUrl: String): List<DirEntry> =
        withContext(Dispatchers.IO) {
            checkConfigured()
            val body = """
                <?xml version="1.0" encoding="utf-8"?>
                <d:propfind xmlns:d="DAV:"><d:prop><d:displayname/><d:resourcetype/><d:getlastmodified/></d:prop></d:propfind>
            """.trimIndent().toRequestBody("application/xml; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url(if (dirUrl.endsWith("/")) dirUrl else "$dirUrl/")
                .header("Authorization", authHeader())
                .header("Depth", "1")
                .method("PROPFIND", body)
                .build()
            val xml = executeUse(request) { response ->
                when {
                    response.isSuccessful -> readPropfindBody(response)
                    // UUID 文件夹尚不存在 = 首次同步，视为空远端（后续 MKCOL/PUT 会建）
                    response.code == 404 -> return@withContext emptyList()
                    else -> throw httpError("列出远端目录", response.code, errorDetail(response))
                }
            }
            val dirPath = runCatching { decodeHref(URI(dirUrl).path) }
                .getOrDefault("").trimEnd('/')
            responseRegex.findAll(xml).mapNotNull { match ->
                val content = match.groupValues[1]
                val href = hrefRegex.find(content)?.groupValues?.get(1)?.trim()
                    ?: return@mapNotNull null
                val decoded = decodeHrefStrict(unescapeXmlEntities(href))
                    ?: return@mapNotNull null
                val path = hrefPath(decoded).trimEnd('/')
                if (path.isEmpty() || path == dirPath) return@mapNotNull null
                val name = path.substringAfterLast("/")
                // '.'/'..'/空/控制字符名不进列表：'..' 进了清理列表会被
                // 拼成父目录的 DELETE（见 isSafeEntryName）。
                if (!isSafeEntryName(name)) return@mapNotNull null
                val isCollection = collectionRegex.containsMatchIn(content)
                val mtime = parseLastModified(
                    lastModifiedRegex.find(content)?.groupValues?.get(1),
                )
                DirEntry(name, isCollection, mtime)
            }.distinct().take(MAX_PROPFIND_ENTRIES).toList()
        }

    /** MKCOL（失败只记日志：目录已存在回 405 属正常，后续 PUT 会报真实原因）。 */
    private suspend fun mkcolQuiet(url: String) {
        runCatchingCancellable {
            val request = Request.Builder()
                .url(url)
                .header("Authorization", authHeader())
                .method("MKCOL", "".toRequestBody(null))
                .build()
            executeUse(request) { response ->
                if (!response.isSuccessful && response.code != 405) {
                    Timber.w("MKCOL ${UserDictPrefs.redactedHost(url)} -> HTTP ${response.code}")
                }
            }
        }.onFailure { Timber.w(it, "MKCOL failed: ${UserDictPrefs.redactedHost(url)}") }
    }

    /** 下载结果三态：OK 成功落盘；NOT_FOUND 远端无此文件；FAILED 真失败。 */
    internal enum class HttpGetResult { OK, NOT_FOUND, FAILED, EMPTY }

    /** 词典阶段按下载四态的动作：OK 导入、NOT_FOUND 跳过合并、FAILED 本词典失败；EMPTY（远端空文件）仍按本词典失败计，保持现行部分成功口径（与方案下载的跳过不同：词典单本失败本就只记失败、不中断整段）。 */
    internal enum class DictDownloadAction { IMPORT, SKIP, FAIL }

    internal fun dictDownloadAction(result: HttpGetResult): DictDownloadAction = when (result) {
        HttpGetResult.OK -> DictDownloadAction.IMPORT
        HttpGetResult.NOT_FOUND -> DictDownloadAction.SKIP
        HttpGetResult.FAILED -> DictDownloadAction.FAIL
        HttpGetResult.EMPTY -> DictDownloadAction.FAIL
    }

    /** 方案下载结果摘要：count 为换位文件数，skippedEmpty 为远端空文件（跳过、本地不动、下次重下）。 */
    data class SchemeDownloadSummary(val count: Int, val skippedEmpty: List<String>)

    /** 方案阶段按下载四态的动作：OK 计入换位、NOT_FOUND 忽略（远端已删）、EMPTY 跳过不失败、FAILED 整段失败。 */
    internal enum class SchemeDownloadAction { COUNT, IGNORE, SKIP_EMPTY, FAIL }

    internal fun schemeDownloadAction(result: HttpGetResult): SchemeDownloadAction = when (result) {
        HttpGetResult.OK -> SchemeDownloadAction.COUNT
        HttpGetResult.NOT_FOUND -> SchemeDownloadAction.IGNORE
        HttpGetResult.EMPTY -> SchemeDownloadAction.SKIP_EMPTY
        HttpGetResult.FAILED -> SchemeDownloadAction.FAIL
    }

    /**
     * 词典同步跳过名单：stats 是方案 input_stats.db_name 声明的输入统计数据库
     * （/tj、/btj 等统计查询用），不是用户词库；它以 stats.userdb 落盘故出现在
     * 词典列表里，但导出恒返回 -1。本机统计数据不跨设备同步，跳过不计失败。
     */
    internal fun isSyncSkippedDict(dict: String): Boolean = dict == "stats"

    /**
     * 上下文版跳过判定：stats 恒跳过；wanxiang_lite 在 wanxiang
     * 同时存在时跳过——它是 Lite→Base 迁移保留的回滚原库，词已
     * 复制/合并进 wanxiang，再同步会把旧词以 Lite 名义写回远端。
     * 只有 Lite 一本时（自带 Lite 方案集）照常同步。
     */
    internal fun isSyncSkippedDict(dict: String, allDicts: List<String>): Boolean =
        dict == "stats" ||
            (dict == BaseMigration.LITE_DICT && BaseMigration.BASE_DICT in allDicts)

    /**
     * rename 参数仅供单测注入失败；生产路径用 File.renameTo。
     */
    internal fun atomicReplace(
        tmp: File,
        target: File,
        rename: (File, File) -> Boolean = { a, b -> a.renameTo(b) },
    ): Boolean {
        if (!rename(tmp, target)) {
            tmp.delete()
            return false
        }
        return true
    }

    /**
     * 远端父目录链（自顶向下，不含文件本身）：WebDAV MKCOL 只建单级，
     * PUT 的父目录缺失即 409——上传前必须逐级建。纯函数，供单测。
     */
    internal fun remoteParentDirRels(fullRel: String): List<String> {
        val segments = fullRel.split("/").dropLast(1)
        val out = mutableListOf<String>()
        var prefix = ""
        for (segment in segments) {
            prefix = if (prefix.isEmpty()) segment else "$prefix/$segment"
            out.add(prefix)
        }
        return out
    }

    /**
     * 上传前逐级建父目录（用户 2026-10-28 诊断包：FAB 方案上传 HTTP 409，
     * 因 schemes/<目录名>/ 及更深父目录从未建过）。本调用内去重；
     * MKCOL 失败只记日志，PUT 会报出真实原因（与 ensureSchemesDir 同口径）。
     */
    private suspend fun ensureRemoteParentDirs(fullRel: String, ensured: MutableSet<String>) {
        for (prefix in remoteParentDirRels(fullRel)) {
            if (ensured.add(prefix)) {
                mkcolQuiet(remoteUrl(prefix))
            }
        }
    }

    private suspend fun httpPutFile(url: String, file: File) {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", authHeader())
            .put(file.asRequestBody("application/octet-stream".toMediaType()))
            .build()
        executeUse(request) { response ->
            if (!response.isSuccessful) {
                // 报错带上失败文件的 URL：此前只有状态码，定不了是哪一级父目录缺失。
                throw httpError("上传", response.code, errorDetail(response), url)
            }
        }
    }

    /**
     * GET 到目标文件（流式 + 上限），三态返回。
     * 原子替换：先写同目录 tmp、校验（非空；有 Content-Length 则核对长度）
     * 成功后直接 rename 覆盖目标，全程不预删旧目标；rename 失败或任何
     * 失败路径只删 tmp、旧目标原样保留。真失败返回 FAILED（不抛错，
     * 调用方按三态记账），404 返回 NOT_FOUND。
     */
    private suspend fun httpGetToFile(
        url: String,
        target: File,
        maxBytes: Long = MAX_SYNC_FILE_BYTES,
    ): HttpGetResult {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", authHeader())
            .header("Accept-Encoding", "identity")
            .get()
            .build()
        return runCatchingCancellable {
            executeUse(request) { response ->
                when {
                    response.code == 404 -> HttpGetResult.NOT_FOUND
                    !response.isSuccessful ->
                        throw httpError("下载", response.code, errorDetail(response))
                    else -> {
                        val body = response.body
                            ?: throw IllegalStateException("下载内容为空")
                        val parent = target.parentFile
                            ?: throw IllegalStateException("下载目标无父目录")
                        // 声明长度已超上限就不开读：流式上限仍兜底无声明/谎报长度。
                        if (body.contentLength() > maxBytes) {
                            throw IllegalStateException("下载文件超过大小上限")
                        }
                        val tmp = File(parent, "${target.name}.tmp-${System.nanoTime()}")
                        try {
                            val written = tmp.outputStream().use { out ->
                                ThrottledInputStream(
                                    body.byteStream(), SYNC_DOWNLOAD_BYTES_PER_SECOND,
                                ).copyToWithLimit(out, maxBytes)
                            }
                            val declared = body.contentLength()
                            if (written == 0L) {
                                // 远端空文件：声明长度>0却实得 0 是截断，仍按失败；
                                // 声明 0 或未知长度且实得 0 才是真空文件：不写盘、
                                // 不失败，调用方按跳过处理（本地旧文件不动，下次重下）。
                                if (declared > 0) throw IllegalStateException("下载长度与 Content-Length 不符")
                                tmp.delete()
                                return@executeUse HttpGetResult.EMPTY
                            }
                            if (declared >= 0 && written != declared) {
                                throw IllegalStateException("下载长度与 Content-Length 不符")
                            }
                            if (!atomicReplace(tmp, target)) {
                                throw IllegalStateException("下载文件替换失败，旧文件已保留")
                            }
                        } catch (e: Exception) {
                            tmp.delete()
                            throw e
                        }
                        HttpGetResult.OK
                    }
                }
            }
        }.onFailure { Timber.w(it, "Dir sync download failed: ${UserDictPrefs.redactedHost(url)}") }
            .getOrElse { HttpGetResult.FAILED }
    }

    // ---------------- 方案目录同步（多目录口径） ----------------
    // 远端布局：同步根下单一 schemes/ 文件夹，内按目录名分层
    // （schemes/<目录名>/<方案文件>）；只增量、不删对端任何文件；
    // 与词典同步共用 syncMutex（不另设锁、不跨触发）。

    private fun schemesUrl(): String = "${UserDictPrefs.syncDirUrl()}/schemes"

    private suspend fun ensureSchemesDir() {
        ensureSyncDir()
        mkcolQuiet(schemesUrl())
    }

    // 受保护条目（.6 口径＋ .5 排除规则续留）：build 段、.userdb 段、
    // 顶层 scheme-archive 目录，以及 installation.yaml、.userdict.txt、
    // .gram、.lock、.log、.tmp 文件（部署元数据、词典文本快照、大
    // 模型与临时锁不走文件同步通道，见已删 SchemeDirSyncTest 的用例）。
    private fun isProtectedSchemeRel(rel: String): Boolean {
        val segments = rel.split('/')
        if (segments.firstOrNull() == "scheme-archive") return true
        for (segment in segments) {
            if (segment == "build" || segment.endsWith(".userdb")) return true
        }
        val fileName = rel.substringAfterLast('/')
        return fileName == "installation.yaml" ||
            fileName.endsWith(".userdict.txt") ||
            fileName.endsWith(".gram") ||
            fileName.endsWith(".lock") ||
            fileName.endsWith(".log") ||
            fileName.endsWith(".tmp")
    }

    internal fun isValidSchemeRel(rel: String): Boolean {
        if (rel.isEmpty() || rel.startsWith("/")) return false
        val segments = rel.split('/')
        for (segment in segments) {
            if (segment.isEmpty() || segment == "." || segment == "..") {
                return false
            }
            if ('\\' in segment) return false
            if (segment.any { it.code < 0x20 || it.code == 0x7f }) return false
        }
        return !isProtectedSchemeRel(rel)
    }

    /**
     * 相对路径里是否有段首为 . 的段（如 .hidden）。
     * 下载侧只对目录条目调用，效果即拦住整棵点号目录子树；
     * 不对文件条目调用，文件仍走 isValidSchemeRel 的口径。
     */
    internal fun hasDotDirSegment(rel: String): Boolean =
        rel.split('/').any { it.startsWith(".") }

    /**
     * 收集待上传的方案文件（相对路径含目录名前缀）。
     * 根下 build 目录、点号目录与 scheme-archive（同名目录归档，
     * 非方案目录）不进同步；符号链接不进同步（防越界读）；
     * 单目录内相对路径超 6 段或受保护条目跳过；总数上限 1000。
     */
    internal fun collectUploadFiles(root: File): List<String> {
        val canonical = root.canonicalFile
        val out = mutableListOf<String>()
        val dirs = canonical.listFiles()
            ?.filter {
                it.isDirectory && it.name != "build" && it.name != "scheme-archive" &&
                    !it.name.startsWith(".")
            }
            ?.sortedBy { it.name }
            ?: emptyList()
        var visitedDirs = 0
        for (dir in dirs) {
            dir.walkTopDown()
                .onEnter { ++visitedDirs <= MAX_VISITED_DIRS }
                .filter { it.isFile }.forEach { file ->
                // 达上限即真跳出（return out），不再遍历剩余文件：
                // 原 return@forEach 只跳过当前文件，整棵树仍会被走完。
                if (out.size >= 1000) return out
                if (file.canonicalFile != file.absoluteFile) return@forEach
                val fileRel = file.relativeTo(dir).path.replace(File.separatorChar, '/')
                if (fileRel.split('/').size > 6) return@forEach
                if (!isValidSchemeRel(fileRel)) return@forEach
                out.add("${dir.name}/$fileRel")
            }
            if (out.size >= 1000) break
        }
        return out
    }

    /**
     * 上传全部方案目录到远端 schemes/（裸 PUT，逐文件失败即整体失败）。
     * 必须在后台线程调用；返回上传文件数。
     */
    suspend fun uploadSchemes(): Result<Int> = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                checkConfigured()
                ensureSchemesDir()
                val root = DataManager.schemeDirsRoot
                val quota = SyncQuota(SYNC_RUN_MAX_BYTES)
                var count = 0
                // 父目录链本调用内去重（含 schemes/ 本身：即使 ensureSchemesDir
                // 的 MKCOL 刚失败，逐级重建也能自愈，不依赖它已成功）。
                val ensuredDirs = mutableSetOf<String>()
                // 诊断日志（同步卡住定位用）：上传文件数＋逐文件，最后一行即卡住的文件。
                val files = collectUploadFiles(root)
                Timber.d("FAB sync: upload files=${files.size}")
                for (rel in files) {
                    Timber.d("FAB sync: upload file $rel")
                    val file = File(root, rel)
                    // 空文件不上传：覆盖远端非空文件只会丢内容。
                    if (file.length() == 0L) continue
                    // 本轮总量配额：超预算即中止本轮（已传文件保留，
                    // 不静默截断），失败记日志进诊断缓冲。
                    if (!quota.tryAdd(file.length())) {
                        Timber.w(
                            "Scheme upload quota exceeded: used=${quota.usedBytes}, " +
                                "next=${file.length()}, max=$SYNC_RUN_MAX_BYTES",
                        )
                        throw IllegalStateException("本轮上传总量超限，已传 $count 个文件后中止")
                    }
                    ensureRemoteParentDirs("schemes/$rel", ensuredDirs)
                    httpPutFile(remoteUrl("schemes/$rel"), file)
                    count++
                }
                count
            }
        }
    }

    /** 方案下载目标：远端相对路径（schemes/ 下）与 PROPFIND 给出的远端修改时间（无则 null）。 */
    internal data class SchemeDownloadTarget(val rel: String, val remoteLastModifiedMs: Long?)

    /**
     * 新旧比较（下载侧）：远端文件是否值得下载覆盖本地文件。
     * 本地不存在 → 下载；远端无修改时间 → 下载（无法证明陈旧时沿用旧行为，
     * 不以缺失的元数据静默丢更新）；远端修改时间晚于本地 → 下载；
     * 远端等于或早于本地 → 跳过，远端旧文件不得覆盖本地新改。
     * 注意：比较双方是服务器时钟与本机文件时钟，时钟偏差下仍可能误判，
     * 但误判方向被收敛：下载成功后本地时间戳钉为远端时间（见换位），
     * 同一远端版本不会因本机时钟偏快而被反复跳过。
     */
    internal fun shouldDownloadSchemeFile(remoteLastModifiedMs: Long?, localFile: File): Boolean {
        // 本地缺失，或活路径被目录占位（损坏态）→ 下载，让下载/换位环节
        // 按旧行为报失败，不以“跳过”把损坏态静默报成功。
        if (!localFile.exists() || localFile.isDirectory) return true
        if (remoteLastModifiedMs == null) return true
        return remoteLastModifiedMs > localFile.lastModified()
    }

    /** 暂存目录名前缀（位于方案根的父目录下，与根同文件系统，换位 rename 可直达）。 */
    internal const val SCHEME_STAGING_PREFIX = ".schemes-download-staging-"

    /**
     * 以本地为底建暂存树：复制 [collectUploadFiles] 选出的全部本地
     * 同步文件（与上传侧同一过滤、同一 6 段内层深度、同一 1000 上限），
     * 并保留各文件原修改时间。受保护条目、点号目录、根下散文件、
     * 超深文件不在底本内，下载与换位都不会触碰它们。
     * 返回复制的相对路径清单。
     */
    internal fun buildSchemeStagingTree(root: File, staging: File): List<String> {
        val rels = collectUploadFiles(root)
        for (rel in rels) {
            val src = File(root, rel)
            val dst = File(staging, rel)
            dst.parentFile?.mkdirs()
            src.copyTo(dst, overwrite = true)
            dst.setLastModified(src.lastModified())
        }
        return rels
    }

    /**
     * 把暂存树换位到活目录：逐文件 rename（同文件系统时原子替换，
     * rename 失败时退回“拷到同目录 tmp 再 rename”）；换位不删除活目录
     * 里任何文件——暂存树没有的文件（受保护条目、本地独有文件、
     * 远端已删而本地仍保留的文件）原样不动。
     * 时间戳：已下载文件换位后钉为远端修改时间（有值时），使下次
     * 新旧比较在同一服务器时钟下收敛；未下载的底本文件换位后恢复
     * 换位前活文件的时间戳，换位本身不改变它们的“新旧”。
     * 任一文件换位失败即抛错：换位是本地操作，网络失败已在换位前
     * 全部拦截；换位中途失败是残余风险——此前已换位的文件保持已换位，
     * 调用方按整体失败处理，下次同步重走下载（远端版本仍以远端时间为准）。
     * 返回换位的文件相对路径清单。
     */
    internal fun commitSchemeStagingTree(
        staging: File,
        root: File,
        downloadedRels: Set<String>,
        remoteLastModifiedMsByRel: Map<String, Long?>,
    ): List<String> {
        val committed = mutableListOf<String>()
        // 只换已下载文件：未下载底本副本不触碰活目录，下载期间
        // 发生的本地修改不被旧副本覆盖。
        for (rel in downloadedRels.sorted()) {
            val staged = File(staging, rel)
            val live = File(root, rel)
            val canonical = live.canonicalFile
            if (canonical != root && !canonical.path.startsWith(root.path + File.separator)) {
                throw IllegalStateException("方案下载换位越界：$rel")
            }
            live.parentFile?.mkdirs()
            val moved = staged.renameTo(live) || run {
                // 跨设备等 rename 失败时的退路：与 httpGetToFile 同口径的 tmp＋rename。
                val tmp = File(live.parentFile, "${live.name}.tmp-${System.nanoTime()}")
                try {
                    staged.copyTo(tmp, overwrite = true)
                    if (!atomicReplace(tmp, live)) {
                        tmp.delete()
                        false
                    } else {
                        staged.delete()
                        true
                    }
                } catch (e: Exception) {
                    tmp.delete()
                    false
                }
            }
            if (!moved) {
                throw IllegalStateException("方案下载换位失败：$rel")
            }
            remoteLastModifiedMsByRel[rel]?.let { live.setLastModified(it) }
            committed += rel
        }
        return committed
    }

    /**
     * 从远端 schemes/ 下载全部方案文件到本地，staging 覆盖式换位：
     * 先以本地为底复制暂存树，再把下载成功的文件叠加进暂存树，
     * 全部成功才换位到活目录；任一下载失败即弃暂存、活目录原样不动。
     * 404 视为远端已删、跳过不计：暂存底本保留本地文件，换位后仍在，
     * 本地文件不因远端删除而消失。
     * 新旧比较：本地已有且远端不更新（无修改时间除外）时跳过下载、
     * 不计数、不失败；远端旧文件不得覆盖本地新改。
     * 深度与上传侧对齐：递归自 schemes/ 根起至 6 层，单目录内路径
     * 至多 6 段（总段数至多 7），与 [collectUploadFiles] 的上限一致；
     * 总数上限 1000。必须在后台线程调用；返回实际下载文件数
     * （跳过的新旧文件与 404 文件均不计入）。
     */
    suspend fun downloadSchemes(): Result<SchemeDownloadSummary> = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                checkConfigured()
                ensureSchemesDir()
                val root = DataManager.schemeDirsRoot.canonicalFile
                val targets = mutableListOf<SchemeDownloadTarget>()
                val seen = mutableSetOf<String>()
                var visitedDirs = 0
                suspend fun collect(dirRel: String, depth: Int) {
                    if (depth > 6 || targets.size >= 1000) return
                    if (++visitedDirs > MAX_VISITED_DIRS) return
                    val dirUrl = if (dirRel.isEmpty()) schemesUrl() + "/" else schemesUrl() + "/" + dirRel + "/"
                    val entries = propfindDirEntries(dirUrl)
                    for (entry in entries) {
                        if (targets.size >= 1000) return
                        val rel = if (dirRel.isEmpty()) entry.relPath else "$dirRel/${entry.relPath}"
                        // 根级 scheme-archive 是同名目录归档，非方案目录，
                        // 上传侧已排除；下载侧同样跳过整棵子树（不删远端旧份）。
                        if (rel.substringBefore('/') == "scheme-archive") continue
                        // 点号目录整棵跳过：只校验 fileRel（第一个 / 之后）
                        // 会漏掉目录名段，远端 .hidden 型目录会被写进
                        // user/.hidden/，而列表页过滤点号目录后成界面
                        // 不可见的隐形目录；此处在递归前拦住整棵子树。
                        if (entry.isDirectory && hasDotDirSegment(rel)) {
                            Timber.w("skip dot scheme dir: $rel")
                            continue
                        }
                        if (entry.isDirectory) {
                            if (depth < 6) collect(rel, depth + 1)
                        } else {
                            val fileRel = rel.substringAfter('/', "")
                            if (fileRel.isEmpty()) continue
                            if (rel.split('/').size > 7) continue
                            if (isValidSchemeRel(fileRel) && seen.add(rel)) {
                                targets += SchemeDownloadTarget(rel, entry.lastModifiedMs)
                            }
                        }
                    }
                }
                collect("", 0)
                // 暂存树与根同文件系统（根的父目录下）；上轮崩溃残留的
                // 同名前缀暂存目录尽力清掉（换位未完成的部分下次重下即可）。
                val stagingParent = root.parentFile ?: appContext.cacheDir
                runCatching {
                    stagingParent.listFiles()
                        ?.filter { it.isDirectory && it.name.startsWith(SCHEME_STAGING_PREFIX) }
                        ?.forEach { it.deleteRecursively() }
                }
                // 暂存先整份复制本地树：可用空间连底本都放不下就先失败，
                // 不复制一半再撑爆磁盘（可用空间未知时不拦，见 hasEnoughSpace）。
                val stagingBytes = collectUploadFiles(root)
                    .sumOf { File(root, it).length() }
                if (!hasEnoughSpace(availableBytes(stagingParent), stagingBytes, 0L)) {
                    throw IllegalStateException("可用空间不足，无法暂存方案下载")
                }
                val staging = File(stagingParent, "$SCHEME_STAGING_PREFIX${System.nanoTime()}")
                try {
                    buildSchemeStagingTree(root, staging)
                    // 本轮下载总量配额（512 MiB，与上传同档）：全部目标
                    // 共享，单文件限额随余量收紧，超限整轮失败弃暂存。
                    val quota = SyncQuota(SYNC_RUN_MAX_BYTES)
                    var count = 0
                    val failed = mutableListOf<String>()
                    val skippedEmpty = mutableListOf<String>()
                    val downloaded = mutableSetOf<String>()
                    val remoteMtimes = mutableMapOf<String, Long?>()
                    for (target in targets) {
                        val rel = target.rel
                        val live = File(root, rel)
                        val canonical = live.canonicalFile
                        if (canonical != root && !canonical.path.startsWith(root.path + File.separator)) {
                            Timber.w("skip schemes download outside root: $rel")
                            failed += rel
                            continue
                        }
                        // 新旧比较在下载前：跳过的文件不进暂存叠加，
                        // 换位后活文件保持本地新版本。
                        if (!shouldDownloadSchemeFile(target.remoteLastModifiedMs, live)) continue
                        val staged = File(staging, rel)
                        staged.parentFile?.mkdirs()
                        val fileLimit = schemeDownloadFileLimit(quota)
                        if (fileLimit <= 0L) {
                            Timber.w("Scheme download quota exceeded: used=${quota.usedBytes}")
                            failed += rel
                            continue
                        }
                        when (schemeDownloadAction(
                            httpGetToFile(remoteUrl("schemes/$rel"), staged, fileLimit)
                        )) {
                            SchemeDownloadAction.COUNT -> {
                                // 下载已按余量限流落盘，记账必成；不成按失败计。
                                if (!quota.tryAdd(staged.length())) {
                                    failed += rel
                                } else {
                                    count++
                                    downloaded += rel
                                    remoteMtimes[rel] = target.remoteLastModifiedMs
                                }
                            }
                            SchemeDownloadAction.IGNORE -> Unit // 远端已删：暂存底本保留，换位后仍在；不计、不失败
                            SchemeDownloadAction.SKIP_EMPTY -> {
                                Timber.w("skip schemes download empty file: $rel")
                                skippedEmpty += rel
                            }
                            SchemeDownloadAction.FAIL -> failed += rel
                        }
                    }
                    if (failed.isNotEmpty()) {
                        throw IllegalStateException("下载方案文件失败：${failed.size} 个")
                    }
                    // 全部成功才换位：此前下载只写暂存，活目录未被触碰。
                    // 空文件只跳过（不进暂存、不换位），不阻断其余文件提交。
                    commitSchemeStagingTree(staging, root, downloaded, remoteMtimes)
                    SchemeDownloadSummary(count, skippedEmpty)
                } finally {
                    staging.deleteRecursively()
                }
            }
        }
    }

    /** UUID 根的直接子项（清理旧残留用）：仅文件可删，文件夹只计跳过。 */
    data class UuidRootEntry(val name: String, val isDirectory: Boolean)

    /**
     * 列出 UUID 根的直接子项（12d 清理旧残留用）。
     * UUID 文件夹不存在（404）视为空（首次同步前）；注意：.5 时代
     * 直接落在 UUID 根下的旧文件与现行按目录分的词典文件夹都在此列出，
     * 调用方只删文件、绝不自动删文件夹，误删活目录的风险由“只删文件”兜底。
     */
    suspend fun listUuidRootEntries(uuid: String): Result<List<UuidRootEntry>> =
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                checkConfigured()
                val url = "${UserDictPrefs.syncDirUrl()}/$uuid"
                propfindDirEntries(url).map { UuidRootEntry(it.relPath, it.isDirectory) }
            }
        }

    /**
     * 删远端单个文件：2xx 或 404（已不在）视为成功，其余返回 false。
     * 只删文件，调用方不得拿它删目录（目录删除不在本函数口径内）。
     */
    suspend fun deleteRemoteFile(url: String): Boolean = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            checkConfigured()
            val request = Request.Builder()
                .url(url)
                .header("Authorization", authHeader())
                .delete()
                .build()
            executeUse(request) { response ->
                response.isSuccessful || response.code == 404
            }
        }.getOrDefault(false)
    }

    /**
     * UUID 根下某文件的远端 URL（按段编码，与下载路径同口径）。
     * uuid 与 name 任一段是 '.'/'..'/空/控制字符即拒绝拼 URL：
     * '..' 不编码会被 OkHttp 归一化掉，DELETE 会落到同步根目录。
     * 列表侧（propfindDirEntries）已滤掉这类名字，这里是第二道门。
     */
    fun uuidFileUrl(uuid: String, name: String): String {
        require(isSafeEntryName(uuid) && isSafeEntryName(name)) {
            "远端条目名非法，拒绝拼删除 URL"
        }
        return dirUrl("${UserDictPrefs.syncDirUrl()}/$uuid", name)
    }

    /**
     * 词典全量同步（自旧 syncSchemeDir 第 3 步抽出，口径原样保留）：
     * 每本词典先下载合并再 PUT；单本失败记 failed、不中止循环；
     * 取词典列表失败则整体失败。stats（输入统计数据库，非用户词库）
     * 跳过不计失败。远端布局沿用旧口径（uuid/当前目录），
     * 不动已存词典位置；与方案上传/下载共用 syncMutex。
     * 成功时返回失败词典文件名清单（空＝全部成功）。
     */
    /**
     * 目录同步的下载合并一步（E-M3 的复读重合并复用）：GET 远端词典文件
     * 并合并导入本地，返回下载到的远端裸字节哈希（复读比较的基准）；
     * 远端无此文件时返回 null（首次上传）；真失败抛错。临时文件用后即删。
     */
    private suspend fun downloadAndImportDict(
        session: RimeSession,
        dict: String,
        remoteDictUrl: String,
    ): String? {
        val tmpIn = File(appContext.cacheDir, "dirsync-download-$dict-${System.nanoTime()}.txt")
        try {
            return when (dictDownloadAction(httpGetToFile(remoteDictUrl, tmpIn))) {
                DictDownloadAction.IMPORT -> {
                    val snapshotHash = tmpIn.inputStream().use {
                        sha256Stream(it, MAX_SYNC_FILE_BYTES)
                    }
                    // 原生快照（码在前）先转置为词在前再走合并校验，
                    // 与 downloadLocked 同口径。
                    if (isSnapshotContentFile(tmpIn)) {
                        convertUserDbSnapshotInPlace(tmpIn)
                    } else {
                        convertSnapshotWeightsInPlace(tmpIn)
                    }
                    convertUntonedCodesForBase(dict, tmpIn)
                    // 目录同步的下载合并同样走安全流程：批级问题整批拒绝→
                    // 合并前备份 before-merge.json→行级问题跳过该行、其余
                    // 照常导入→批内取较大权重去重后导入；空文件直接跳过
                    // （与 downloadLocked 同口径，见该处注释）。
                    // 注意：本路的跳过明细暂未接停 PUT 守卫（1.6 只覆盖
                    // upload() 的 PUT；目录同步的 PUT 在下方，待另定）。
                    UserDictMergeSafety.mergeValidatedBatch(
                        dictName = dict,
                        batchFile = tmpIn,
                        batchLabel = remoteFileName(dict),
                        filesDir = appContext.filesDir,
                        cacheDir = appContext.cacheDir,
                        allowEmpty = true,
                        exportCurrent = { tmp ->
                            session.runOnReady { exportUserDictLive(dict, tmp.absolutePath) }
                        },
                        importFile = { file ->
                            session.runOnReady {
                                UserDictManager.importUserDictInChunks(file) { chunk ->
                                    importUserDictLive(dict, chunk.absolutePath)
                                }
                            }
                        },
                    )
                    snapshotHash
                }
                DictDownloadAction.SKIP -> null // 首次上传，跳过合并
                DictDownloadAction.FAIL ->
                    throw IllegalStateException("下载词典失败：$dict")
            }
        } finally {
            tmpIn.delete()
        }
    }

    suspend fun syncAllDicts(session: RimeSession): Result<List<String>> = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                checkConfigured()
                val uuid = RimeSyncPrefs.syncFolderUuid(appContext)
                val dir = com.jobeen.ime.data.manager.SchemeDirs.currentDirName(appContext)
                val uuidBase = "${UserDictPrefs.syncDirUrl()}/$uuid"
                val base = "$uuidBase/${URLEncoder.encode(dir, Charsets.UTF_8.name()).replace("+", "%20")}"
                ensureSyncDir()
                mkcolQuiet(uuidBase)
                mkcolQuiet(base)
                val failed = mutableListOf<String>()
                // 本轮上传配额（512 MiB，SYNC_RUN_MAX_BYTES）：本轮所有词典
                // 的 PUT 共享，超限的词典记 failed、其余词典继续（与本函数
                // “单本失败不中止循环”的口径一致）。
                val quota = SyncQuota(SYNC_RUN_MAX_BYTES)
                val dicts = session.runOnReady { getUserDictList() }
                runCatchingCancellable { ensureBaseMerge(session) }
                    .onFailure { Timber.w(it, "base merge failed, retry next sync") }
                for (dict in dicts) {
                    if (isSyncSkippedDict(dict, dicts)) {
                        Timber.d("Dir sync dict skipped: $dict")
                        continue
                    }
                    runCatchingCancellable {
                        runCatchingCancellable {
                            mergeOtherDeviceSnapshots(session, dict)
                        }.onFailure {
                            Timber.w(it, "merge other device snapshots failed: $dict")
                        }
                        val remoteDictUrl = dirUrl(base, remoteFileName(dict))
                        // 下载合并进本地（基准哈希 = 刚下载的远端裸字节）
                        val snapshotHash =
                            downloadAndImportDict(session, dict, remoteDictUrl)
                        val tmpOut = File(appContext.cacheDir, "dirsync-upload-$dict-${System.nanoTime()}.txt")
                        try {
                            val count = session.runOnReady {
                                exportUserDictLive(dict, tmpOut.absolutePath)
                            }
                            if (count < 0) {
                                throw IllegalStateException("导出用户词典失败：$dict（码 $count）")
                            }
                            // PUT 前复读（E-M3，与 upload() 同口径）：下载合并
                            // 与 PUT 之间远端又被改过时，重合并重导出再试
                            // （有限次）；复读／合并抛错即本词典失败，不在
                            // 未核实的情况下覆盖远端。
                            putWithRereadRetry(
                                initialHash = snapshotHash,
                                fetchHash = {
                                    fetchRemoteUrlHash(remoteDictUrl, MAX_SYNC_FILE_BYTES)
                                },
                                mergeAndReexport = {
                                    val newHash = downloadAndImportDict(
                                        session, dict, remoteDictUrl
                                    )
                                    tmpOut.delete()
                                    val newCount = session.runOnReady {
                                        exportUserDictLive(dict, tmpOut.absolutePath)
                                    }
                                    if (newCount < 0) {
                                        throw IllegalStateException("导出用户词典失败：$dict（码 $newCount）")
                                    }
                                    newHash
                                },
                                put = {
                                    if (!quota.tryAdd(tmpOut.length())) {
                                        throw IllegalStateException(
                                            "本轮上传总量超限（上限 512 MiB），词典“$dict”本次上传已中止，" +
                                                "未覆盖远端",
                                        )
                                    }
                                    httpPutFile(remoteDictUrl, tmpOut)
                                },
                            )
                            uploadNativeSnapshot(session, dict)
                        } finally {
                            tmpOut.delete()
                        }
                    }.onFailure {
                        failed += remoteFileName(dict)
                        Timber.w(it, "Dir sync dict failed: $dict")
                    }
                }
                failed
            }
        }
    }


    /**
     * 上传本机原生快照到同步根/<本机标识>/<词典>.userdb.txt。
     * 快照由 native UniformBackup 生成（c/d/t、墓碑、#@/ 元数据
     * 齐全），其他设备原生同步可直接合并。
     */
    private suspend fun uploadNativeSnapshot(session: RimeSession, dictName: String) {
        val uuid = RimeSyncPrefs.syncFolderUuid(appContext)
        ensureSyncDir()
        mkcolQuiet("${UserDictPrefs.syncDirUrl()}/$uuid")
        val tmp = File(
            appContext.cacheDir,
            "webdav-snapshot-$dictName-${System.nanoTime()}.txt",
        )
        try {
            val ok = session.runOnReady {
                exportUserDictSnapshotLive(dictName, tmp.absolutePath)
            }
            if (!ok || !tmp.isFile) {
                throw IllegalStateException("导出原生快照失败：$dictName")
            }
            httpPutFile(
                dirUrl(
                    "${UserDictPrefs.syncDirUrl()}/$uuid",
                    snapshotRemoteFileName(dictName),
                ),
                tmp,
            )
            Timber.i("native snapshot uploaded: %s (%d bytes)", dictName, tmp.length())
        } finally {
            tmp.delete()
        }
    }

    /**
     * 合并其他设备子目录的原生快照进本地词典：PROPFIND 同步根，
     * 对每个非本机、非 schemes 的子目录尝试 GET
     * <子目录>/<词典>.userdb.txt，存在即转置合并（只增不减、
     * 权重取大，见 downloadAndImportDict 的安全合并）。子目录
     * 无此文件（404）跳过；单个设备合并失败记日志继续下一个，
     * 不拖垮整轮同步。
     */
    private suspend fun mergeOtherDeviceSnapshots(session: RimeSession, dictName: String) {
        val uuid = RimeSyncPrefs.syncFolderUuid(appContext)
        val entries = parseRemoteEntries(propfindDirXml())
        val deviceDirs = entries
            .filter { it.isDirectory && it.name != uuid && it.name != "schemes" }
            .map { it.name }
            .distinct()
        for (deviceDir in deviceDirs) {
            val url = dirUrl(
                "${UserDictPrefs.syncDirUrl()}/$deviceDir",
                snapshotRemoteFileName(dictName),
            )
            runCatchingCancellable {
                downloadAndImportDict(session, dictName, url)
            }.onFailure {
                Timber.w(it, "merge snapshot from %s failed: %s", deviceDir, dictName)
            }
        }
    }


    /**
     * wanxiang 下载导入前把无调编码转带调（Base 查询用带调音节拼键，
     * 无调键是死键）。字表缺失时保留原码并记日志，不阻断同步。
     */
    private fun convertUntonedCodesForBase(dictName: String, file: File) {
        if (dictName != BaseMigration.BASE_DICT) return
        val table = ToneCodeConverter.loadCharTable(
            File(DataManager.sharedDataDir, "dicts/zi.dict.yaml"),
        )
        if (table == null) {
            Timber.w("tone convert skipped: zi dict table missing")
            return
        }
        val converted = ToneCodeConverter.convertFileInPlace(file, table)
        if (converted > 0) {
            Timber.i("tone convert download: %d rows untoned -> toned", converted)
        }
    }

    /**
     * Lite→Base 双库合并 + 声调修复（待合并标记触发）：
     * - Lite 原库（若在）全量导出，无调键按字表转带调键合并进 Base；
     * - Base 库里已有的无调死键（迁移复制、同步下载剥声调留下的）
     *   同样转带调键重新导入；
     * - 逐条核对：每条源词的带调键都在 Base 中且权重不小于源权重，
     *   核对通过才清标记；Lite 原库保留不删（回滚备份）；
     * - 核对通过后清理 Base 里的无调死键（负权重墓碑只删无调键
     *   本身，librime UserDbImporter 口径），防死键继续上传污染快照。
     * 转不了的条目（自定义码等）按原码导入核对，不猜、不删。
     * 无标记时直接返回。失败抛错由调用方记日志，下轮同步重试。
     */
    internal suspend fun ensureBaseMerge(session: RimeSession) {
        val dir = DataManager.userDataDir
        if (!BaseMigration.hasPendingMerge(dir)) return
        val table = ToneCodeConverter.loadCharTable(
            File(DataManager.sharedDataDir, "dicts/zi.dict.yaml"),
        ) ?: throw IllegalStateException("声调修复字表缺失，下轮同步重试")
        val stamp = System.nanoTime()
        val liteFile = File(appContext.cacheDir, "base-merge-lite-$stamp.txt")
        val baseFile = File(appContext.cacheDir, "base-merge-base-$stamp.txt")
        val importFile = File(appContext.cacheDir, "base-merge-import-$stamp.txt")
        val tombFile = File(appContext.cacheDir, "base-merge-tomb-$stamp.txt")
        try {
            // 源条目：Lite 全量（若在）+ Base 现有无调死键
            val source = mutableMapOf<Pair<String, String>, Int>()
            if (File(dir, "${BaseMigration.LITE_DICT}.userdb").exists()) {
                val liteCount = session.runOnReady {
                    exportUserDictLive(BaseMigration.LITE_DICT, liteFile.absolutePath)
                }
                if (liteCount < 0) throw IllegalStateException("导出 Lite 用户词失败")
                source.putAll(parseExportEntries(liteFile))
            }
            val baseBeforeCount = session.runOnReady {
                exportUserDictLive(BaseMigration.BASE_DICT, baseFile.absolutePath)
            }
            if (baseBeforeCount < 0) throw IllegalStateException("导出 Base 用户词失败")
            val baseBefore = parseExportEntries(baseFile)
            for ((key, weight) in baseBefore) {
                if (ToneCodeConverter.stripTones(key.second) == key.second &&
                    table.convert(key.first, key.second) != null &&
                    table.convert(key.first, key.second) != key.second
                ) {
                    val old = source[key]
                    if (old == null || weight > old) source[key] = weight
                }
            }
            // 目标条目：带调键（转不了的原码），同键取大权重
            val target = mutableMapOf<Pair<String, String>, Int>()
            for ((key, weight) in source) {
                val toned = table.convert(key.first, key.second) ?: key.second
                val tKey = key.first to toned
                val old = target[tKey]
                if (old == null || weight > old) target[tKey] = weight
            }
            if (target.isNotEmpty()) {
                importFile.bufferedWriter(Charsets.UTF_8).use { writer ->
                    for ((key, weight) in target) {
                        writer.write("${key.first}\t${key.second}\t$weight\n")
                    }
                }
                val imported = session.runOnReady {
                    UserDictManager.importUserDictInChunks(importFile) { chunk ->
                        importUserDictLive(BaseMigration.BASE_DICT, chunk.absolutePath)
                    }
                }
                if (imported < 0) throw IllegalStateException("Lite 用户词合并进 Base 失败")
            }
            val baseCount = session.runOnReady {
                exportUserDictLive(BaseMigration.BASE_DICT, baseFile.absolutePath)
            }
            if (baseCount < 0) throw IllegalStateException("导出 Base 用户词失败")
            val baseEntries = parseExportEntries(baseFile)
            val missing = target.filter { (key, weight) ->
                (baseEntries[key] ?: -1) < weight
            }
            if (missing.isNotEmpty()) {
                throw IllegalStateException(
                    "Lite→Base 合并核对失败：${missing.size}/${target.size} 条未完整并入",
                )
            }
            // 清理无调死键：只删已转带调且核对通过的无调键本身
            val deadKeys = baseBefore.keys.filter { key ->
                val toned = table.convert(key.first, key.second)
                toned != null && toned != key.second &&
                    (baseEntries[key.first to toned] ?: -1) >= (baseBefore[key] ?: 0)
            }
            if (deadKeys.isNotEmpty()) {
                tombFile.bufferedWriter(Charsets.UTF_8).use { writer ->
                    for (key in deadKeys) {
                        writer.write("${key.first}\t${key.second}\t-1\n")
                    }
                }
                val removed = session.runOnReady {
                    UserDictManager.importUserDictInChunks(tombFile) { chunk ->
                        importUserDictLive(BaseMigration.BASE_DICT, chunk.absolutePath)
                    }
                }
                if (removed < 0) throw IllegalStateException("清理无调死键失败")
            }
            BaseMigration.clearPendingMerge(dir)
            Timber.i(
                "base merge verified: source=%d target=%d deadRemoved=%d base=%d entries",
                source.size, target.size, deadKeys.size, baseEntries.size,
            )
        } finally {
            liteFile.delete()
            baseFile.delete()
            importFile.delete()
            tombFile.delete()
        }
    }

    /** 导出文本解析：词⇥码⇥权重 → (词,码)→最大权重。注释/空行跳过。 */
    internal fun parseExportEntries(file: File): Map<Pair<String, String>, Int> {
        val out = mutableMapOf<Pair<String, String>, Int>()
        file.bufferedReader(Charsets.UTF_8).useLines { lines ->
            for (line in lines) {
                if (line.isEmpty() || line.startsWith("#")) continue
                val cols = line.split('\t')
                if (cols.size < 2) continue
                val phrase = cols[0].trim()
                val code = cols[1].trim()
                if (phrase.isEmpty() || code.isEmpty()) continue
                val weight = cols.getOrNull(2)?.trim()?.toIntOrNull() ?: 0
                val key = phrase to code
                val old = out[key]
                if (old == null || weight > old) out[key] = weight
            }
        }
        return out
    }

    /**
     * 单文件同步上限：目录同步路径的单文件下载／复读哈希上限（256MB）。
     * 与本地导入单文件上限（64MB，UserDictManager.MAX_DICT_FILE_BYTES）
     * 分档：目录同步一次可拉多本词典，单本放宽到 256MB；整轮上传总量
     * 另受 SYNC_RUN_MAX_BYTES（512MB）约束。三档全量口径见
     * UserDictMergeSafety 顶部。
     */
    internal const val MAX_SYNC_FILE_BYTES = 256L * 1024 * 1024
}


private val xmlEntityRegex =
    Regex("&(amp|lt|gt|quot|apos|#\\d+|#x[0-9a-fA-F]+);")

/**
 * 还原 XML 文本中的实体引用（PROPFIND 的 href 来自原始 XML 文本，
 * 文件名含 & 等字符时服务器会写成 &amp;，不还原会与本地名对不上）。
 * 单趟替换，&amp; 不会被二次展开。
 */
internal fun unescapeXmlEntities(text: String): String =
    xmlEntityRegex.replace(text) { m ->
        val body = m.groupValues[1]
        when (body) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos" -> "'"
            else -> runCatching {
                val cp = if (body.startsWith("#x")) {
                    body.substring(2).toInt(16)
                } else {
                    body.substring(1).toInt()
                }
                String(Character.toChars(cp))
            }.getOrDefault(m.value)
        }
    }

/**
 * 百分号解码 href。按 Unicode 码点迭代：旧实现按 char 逐个转 UTF-8，
 * 星平面字符（代理对）会被拆开各自编码成替换符而损坏文件名。
 */
internal fun decodeHrefImpl(href: String): String {
    val out = ByteArrayOutputStream()
    var i = 0
    while (i < href.length) {
        val c = href[i]
        if (c == '%' && i + 2 < href.length) {
            val b = href.substring(i + 1, i + 3).toIntOrNull(16)
            if (b != null) {
                out.write(b)
                i += 3
                continue
            }
        }
        val cp = Character.codePointAt(href, i)
        out.write(String(Character.toChars(cp)).toByteArray(Charsets.UTF_8))
        i += Character.charCount(cp)
    }
    return out.toString(Charsets.UTF_8.name())
}


/**
 * 严格百分号解码：非法 % 序列或非法 UTF-8 字节返回 null，
 * 调用方丢弃该条目，不静默改名。合法的 U+FFFD 本身照常保留。
 */
internal fun decodeHrefStrictImpl(href: String): String? {
    val out = ByteArrayOutputStream()
    var i = 0
    while (i < href.length) {
        val c = href[i]
        if (c == '%') {
            if (i + 2 >= href.length) return null
            val b = href.substring(i + 1, i + 3).toIntOrNull(16) ?: return null
            out.write(b)
            i += 3
            continue
        }
        val cp = Character.codePointAt(href, i)
        out.write(String(Character.toChars(cp)).toByteArray(Charsets.UTF_8))
        i += Character.charCount(cp)
    }
    return runCatching {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
            .decode(java.nio.ByteBuffer.wrap(out.toByteArray()))
            .toString()
    }.getOrNull()
}
