package com.jobeen.ime.base.speech

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Messenger
import androidx.core.content.edit
import com.jobeen.ime.base.util.DigestUtil
import com.jobeen.ime.base.util.availableBytes
import com.jobeen.ime.base.util.hasEnoughSpace
import com.jobeen.ime.base.util.mirrorAllowed
import com.jobeen.ime.data.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/**
 * tinyasr 中文模型下载/更新：与 X-ASR 模型目录分开
 * （model/speech-tinyasr），按需下载、失败不毁旧模型。
 *
 * 版本事实＝上游 commit：APK 内置钉死 commit（与原生库同版、
 * 摘要钉死校验）；检查更新查上游 main 最新 commit 比对，
 * 拉不到报未验证、不冒充最新。有新 commit 时下载该 commit 的
 * 模型文件，装入前先实加载验兼容（格式不兼容即中止、保留旧
 * 模型），通过才整体换装并记录 identity。实加载探针一律在
 * 隔离的 :speech 进程做（见 SpeechRecognitionService 的
 * MSG_PROBE_TINYASR）：非钉死 commit 的模型无摘要锚，主进程
 * 绝不直接加载未锚定内容，探针崩溃也只伤 :speech 进程。
 * 非钉死版同时禁止走第三方镜像、只许直连（mirrorAllowed 口径：
 * 无登记摘要时镜像内容无从锚定）。
 */
object TinyAsrModelDownloader {
    /** 与 APK 内置原生库同版的上游 commit（模型与库同源钉死）。 */
    internal const val PINNED_COMMIT = "39021c5372df3d311c9968583c60331e03ab097b"

    private const val OWNER = "dkaraush"
    private const val REPO = "tinyasr"
    private const val ASR_GZ = "zh.tzf.gz"
    private const val VAD_GZ = "silero_vad.onnx.gz"
    internal const val ASR_FILE = "zh.tzf"
    internal const val VAD_FILE = "silero_vad.onnx"

    // 钉死 commit 两文件的 SHA-256（下载校验锚点）
    private val PINNED_SHA256 = mapOf(
        ASR_GZ to "5c381dab6ed388ac485c957835e3fe0d67edaebf00c98163b0666dabab478eea",
        VAD_GZ to "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13",
    )

    private const val PREFS_NAME = "speech_model_prefs"
    private const val KEY_MANIFEST_ID = "manifest_id_tinyasr"
    private const val MAX_FILE_BYTES = 200L * 1024 * 1024

    /** gunzip 解压后单文件硬上限（防压缩炸弹把磁盘写满）。 */
    private const val MAX_EXTRACTED_BYTES = 512L * 1024 * 1024
    private const val BUFFER_SIZE = 32768

    /** :speech 进程探针超时：冷启动拉进程＋加载模型，留足余量。 */
    private const val PROBE_TIMEOUT_MS = 120_000L

    private val client = OkHttpClient.Builder().followSslRedirects(false)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS).build()

    /** 检查更新公示的目标 commit，download 固定使用（同 X-ASR 口径）。 */
    @Volatile
    private var announcedCommit: String? = null

    private val downloadMutex = Mutex()

    /** tinyasr 模型是否已完整落盘（两文件都在且非空）。 */
    fun isInstalled(dir: File = App.tinyAsrModelDir): Boolean =
        File(dir, ASR_FILE).let { it.isFile && it.length() > 0 } &&
            File(dir, VAD_FILE).let { it.isFile && it.length() > 0 }

    fun storedIdentity(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MANIFEST_ID, null)

    /** 已装模型版本短号（identity 里的 commit 前 7 位）；无记录返回空串。 */
    fun installedVersionLabel(context: Context): String =
        storedIdentity(context)?.split(":")?.getOrNull(1)?.take(7) ?: ""

    /**
     * identity 格式：tinyasr:commit:gz摘要×2:解压后摘要×2。
     * 解压后摘要供检查更新时核对落盘文件是否损坏（损坏报有更新、
     * 可重下修复）；旧格式只有前四段，无解压摘要时不核对。
     */
    private fun storeIdentity(
        context: Context,
        commit: String,
        asrSha: String,
        vadSha: String,
        asrExtractedSha: String = "",
        vadExtractedSha: String = "",
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(
                KEY_MANIFEST_ID,
                "tinyasr:$commit:$asrSha:$vadSha:$asrExtractedSha:$vadExtractedSha",
            )
        }
    }

    /** 落盘模型与 identity 登记的解压后摘要是否一致；无登记返回 true（不核对）。 */
    private suspend fun installedFilesIntact(context: Context): Boolean {
        val parts = storedIdentity(context)?.split(":") ?: return true
        val asrSha = parts.getOrNull(4)?.ifEmpty { null } ?: return true
        val vadSha = parts.getOrNull(5)?.ifEmpty { null } ?: return true
        val dir = App.tinyAsrModelDir
        return DigestUtil.sha256HexCancellable(File(dir, ASR_FILE))
            .equals(asrSha, ignoreCase = true) &&
            DigestUtil.sha256HexCancellable(File(dir, VAD_FILE))
                .equals(vadSha, ignoreCase = true)
    }

    private fun storedCommit(context: Context): String? =
        storedIdentity(context)?.split(":")?.getOrNull(1)?.ifEmpty { null }

    suspend fun checkForUpdate(context: Context): ModelDownloader.UpdateCheckResult =
        withContext(Dispatchers.IO) {
            val latest = fetchLatestCommit()
            val installed = isInstalled()
            // 落盘文件与登记摘要对不上＝模型已损坏：报有更新、
            // 点按即重下修复。哪怕上游拉不到也照报（download 回
            // 落钉死版修复），不让损坏模型卡在「未验证」无路可修
            if (installed && !installedFilesIntact(context)) {
                if (latest != null) announcedCommit = latest
                return@withContext ModelDownloader.UpdateCheckResult.HasUpdate
            }
            if (latest == null) {
                // 上游拉不到：未验证，不冒充已是最新
                return@withContext ModelDownloader.UpdateCheckResult.Unverified
            }
            announcedCommit = latest
            val localCommit = storedCommit(context)
            when {
                !installed -> ModelDownloader.UpdateCheckResult.HasUpdate
                localCommit == latest -> ModelDownloader.UpdateCheckResult.UpToDate
                localCommit == null -> {
                    // 文件在盘但无记录（旧装/手动放）：以钉死版为基线记录，
                    // 上游已前进则报有更新，不误报最新
                    if (latest == PINNED_COMMIT) {
                        storeIdentity(
                            context, PINNED_COMMIT,
                            PINNED_SHA256.getValue(ASR_GZ), PINNED_SHA256.getValue(VAD_GZ),
                        )
                        ModelDownloader.UpdateCheckResult.UpToDate
                    } else {
                        ModelDownloader.UpdateCheckResult.HasUpdate
                    }
                }
                else -> ModelDownloader.UpdateCheckResult.HasUpdate
            }
        }

    private fun fetchLatestCommit(): String? = runCatching {
        val request = Request.Builder()
            .url("https://api.github.com/repos/$OWNER/$REPO/commits/main")
            .header("Accept", "application/vnd.github+json")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val body = response.body?.string() ?: return@use null
            JSONObject(body).optString("sha").ifEmpty { null }
        }
    }.getOrElse {
        Timber.w(it, "tinyasr latest commit fetch failed")
        null
    }

    suspend fun download(
        context: Context,
        onProgress: (ModelDownloader.Progress) -> Unit = {},
        onExtract: (current: Long, total: Long) -> Unit = { _, _ -> },
    ): Boolean {
        downloadMutex.lock()
        try {
            return withContext(Dispatchers.IO) {
                val commit = announcedCommit ?: PINNED_COMMIT
                val files = listOf(ASR_GZ, VAD_GZ)
                val staging = File(App.modelDir, App.tinyAsrModelDir.name + ".tmp")
                try {
                    staging.deleteRecursively()
                    check(staging.mkdirs()) { "staging mkdir failed" }
                    val shas = mutableMapOf<String, String>()
                    val extractedShas = mutableMapOf<String, String>()
                    files.forEachIndexed { index, name ->
                        currentCoroutineContext().ensureActive()
                        val gz = File(App.downloadDir, "tinyasr-$name")
                        if (!downloadFile(commit, name, gz) { read, total ->
                                onProgress(
                                    ModelDownloader.Progress(
                                        index + 1, files.size, name, read, total,
                                    ),
                                )
                            }
                        ) {
                            return@withContext false
                        }
                        val sha = DigestUtil.sha256HexCancellable(gz)
                        val pinned = if (commit == PINNED_COMMIT) PINNED_SHA256[name] else null
                        if (pinned != null && !sha.equals(pinned, ignoreCase = true)) {
                            Timber.e("tinyasr model SHA-256 mismatch: %s", name)
                            gz.delete()
                            return@withContext false
                        }
                        shas[name] = sha
                        // gunzip 落盘到 staging（C API 吃未压缩文件）；
                        // 解压前按压缩体积两倍估算核对余量
                        if (!hasEnoughSpace(
                                availableBytes(staging), gz.length() * 2, gz.length(),
                            )
                        ) {
                            Timber.e("tinyasr extract refused: insufficient space")
                            gz.delete()
                            return@withContext false
                        }
                        onExtract(index.toLong(), files.size.toLong())
                        val extracted = File(staging, name.removeSuffix(".gz"))
                        gunzip(gz, extracted)
                        extractedShas[name] = DigestUtil.sha256HexCancellable(extracted)
                        gz.delete()
                    }
                    if (!isInstalled(staging)) return@withContext false
                    // 装入前实加载验兼容（loadModel＋newSession）：
                    // 新 commit 模型格式若与内置原生库不兼容，在此
                    // 中止、旧模型原样保留。探针在 :speech 隔离进程
                    // 做，主进程不加载未锚定的模型内容
                    val probeOk = probeInSpeechProcess(
                        context,
                        File(staging, ASR_FILE),
                        File(staging, VAD_FILE),
                    )
                    if (!probeOk) {
                        Timber.e("tinyasr model load probe failed, keeping old model")
                        return@withContext false
                    }
                    replaceDir(staging, App.tinyAsrModelDir)
                    storeIdentity(
                        context, commit,
                        shas.getValue(ASR_GZ), shas.getValue(VAD_GZ),
                        extractedShas.getValue(ASR_GZ),
                        extractedShas.getValue(VAD_GZ),
                    )
                    true
                } catch (e: Throwable) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    Timber.e(e, "tinyasr model download/install failed")
                    false
                } finally {
                    runCatching { staging.deleteRecursively() }
                }
            }
        } finally {
            downloadMutex.unlock()
        }
    }

    /**
     * 主地址 raw 直连；失败后是否试 gh-proxy 镜像按 mirrorAllowed
     * 口径：只有钉死 commit（有登记摘要强校验）才许走镜像，
     * 非钉死版无摘要锚、只许直连，镜像内容无从锚定。
     */
    private suspend fun downloadFile(
        commit: String,
        name: String,
        target: File,
        onRead: (Long, Long) -> Unit,
    ): Boolean {
        val raw = "https://raw.githubusercontent.com/$OWNER/$REPO/$commit/models/$name"
        if (downloadOnce(raw, target, onRead)) return true
        val pinnedSha = if (commit == PINNED_COMMIT) PINNED_SHA256[name].orEmpty() else ""
        if (!mirrorAllowed(pinnedSha)) {
            Timber.w("tinyasr download failed, mirror not allowed (unpinned): %s", name)
            return false
        }
        Timber.w("tinyasr download failed on primary, retrying via mirror: %s", name)
        return downloadOnce("https://gh-proxy.org/$raw", target, onRead)
    }

    /**
     * 在 :speech 隔离进程实加载 staging 模型验兼容（loadModel＋
     * newSession＋释放，服务端执行）：绑定服务、发探针消息、等
     * 回信。超时、绑定失败、探针进程崩溃（断连）一律判失败，
     * 调用方保留旧模型；主进程不碰未锚定的模型内容。
     */
    private suspend fun probeInSpeechProcess(
        context: Context,
        asr: File,
        vad: File,
    ): Boolean {
        val appContext = context.applicationContext
        var connection: ServiceConnection? = null
        var bound = false
        val result = try {
            withTimeoutOrNull(PROBE_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val conn = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                        if (binder == null) {
                            if (cont.isActive) cont.resume(false)
                            return
                        }
                        val replyMessenger = Messenger(Handler(Looper.getMainLooper()) { msg ->
                            if (msg.what == SpeechIpc.MSG_PROBE_RESULT && cont.isActive) {
                                cont.resume(msg.data?.getBoolean(SpeechIpc.KEY_PROBE_OK) == true)
                            }
                            true
                        })
                        val request = SpeechIpc.message(
                            SpeechIpc.MSG_PROBE_TINYASR,
                            asrPath = asr.absolutePath,
                            vadPath = vad.absolutePath,
                        )
                        request.replyTo = replyMessenger
                        runCatching { Messenger(binder).send(request) }
                            .onFailure { if (cont.isActive) cont.resume(false) }
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        // 探针进程崩溃/被回收：判失败，不装新模型
                        if (cont.isActive) cont.resume(false)
                    }

                    override fun onBindingDied(name: ComponentName?) {
                        if (cont.isActive) cont.resume(false)
                    }
                }
                connection = conn
                bound = runCatching {
                    appContext.bindService(
                        Intent(appContext, SpeechRecognitionService::class.java),
                        conn,
                        Context.BIND_AUTO_CREATE,
                    )
                }.getOrDefault(false)
                if (!bound && cont.isActive) cont.resume(false)
            }
            }
        } finally {
            // 完成/超时/取消后统一解绑（探针绑定不常驻）
            if (bound) connection?.let {
                runCatching { appContext.unbindService(it) }
            }
        }
        return result == true
    }

    private suspend fun downloadOnce(
        url: String,
        target: File,
        onRead: (Long, Long) -> Unit,
    ): Boolean {
        val part = File(target.path + ".part")
        return try {
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use false
                val body = response.body ?: return@use false
                val total = body.contentLength()
                if (total > MAX_FILE_BYTES) {
                    Timber.w("tinyasr download refused: too large total=%d", total)
                    part.delete()
                    return@use false
                }
                // 空间预检：待下体积＋三倍预留（解压＋staging 换装
                // 各需整包量级空间）；总量/余量未知时不拦
                target.parentFile?.mkdirs()
                if (!hasEnoughSpace(availableBytes(target.parentFile), total, total * 3)) {
                    Timber.w("tinyasr download refused: insufficient space total=%d", total)
                    part.delete()
                    return@use false
                }
                var downloaded = 0L
                var lastReported = 0L
                var overCap = false
                val coroutineContext = currentCoroutineContext()
                FileOutputStream(part).use { output ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            coroutineContext.ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            // 超限在写该块前真正中止（旧实现 return@use
                            // 只退出内层 use，随后仍把残缺 .part rename
                            // 成正式文件）；中止后删 .part、不 rename
                            if (downloaded + count > MAX_FILE_BYTES) {
                                overCap = true
                                break
                            }
                            downloaded += count
                            output.write(buffer, 0, count)
                            if (downloaded - lastReported >= 256 * 1024L) {
                                onRead(downloaded, total)
                                lastReported = downloaded
                            }
                        }
                    }
                    if (!overCap) output.fd.sync()
                }
                if (overCap) {
                    Timber.w("tinyasr download aborted: exceeds size cap")
                    part.delete()
                    return@use false
                }
                onRead(downloaded, total)
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    Timber.w("tinyasr download rename failed: %s", target.name)
                    part.delete()
                    return@use false
                }
                true
            }
        } catch (e: Throwable) {
            // 无续传口径：失败/取消都删 .part，不留残缺文件占空间
            part.delete()
            if (e is kotlinx.coroutines.CancellationException) throw e
            Timber.w(e, "tinyasr download failed: %s", url)
            false
        }
    }

    /** gunzip 落盘并强制解压后上限：超限中止、删残缺目标、抛错由调用方判失败。 */
    private fun gunzip(source: File, target: File) {
        try {
            GZIPInputStream(source.inputStream().buffered()).use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var written = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (written + count > MAX_EXTRACTED_BYTES) {
                            throw IOException("tinyasr extracted file exceeds size cap")
                        }
                        written += count
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
        } catch (e: Throwable) {
            target.delete()
            throw e
        }
    }

    /** staging 整体换到目标目录：旧目录先让位备份，新目录就位校验后删备份，失败回滚。 */
    private fun replaceDir(staging: File, target: File) {
        val parent = target.parentFile ?: error("no parent: $target")
        parent.mkdirs()
        val backup = File(parent, target.name + ".old")
        if (!target.exists() && backup.exists()) {
            if (!backup.renameTo(target)) throw IOException("restore backup failed")
        }
        if (target.exists() && backup.exists()) backup.deleteRecursively()
        val hadOld = target.exists()
        if (hadOld && !target.renameTo(backup)) throw IOException("move old aside failed")
        if (!staging.renameTo(target)) {
            if (hadOld) backup.renameTo(target)
            throw IOException("move new into place failed")
        }
        if (hadOld) {
            if (!isInstalled(target)) {
                target.deleteRecursively()
                backup.renameTo(target)
                throw IOException("installed model incomplete, old restored")
            }
            backup.deleteRecursively()
        }
        Timber.i("tinyasr model installed: %s", target.absolutePath)
    }
}
