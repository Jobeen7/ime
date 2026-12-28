package com.jobeen.ime.base.speech

import android.content.Context
import androidx.core.content.edit
import com.jobeen.ime.base.util.DigestUtil
import com.jobeen.ime.data.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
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
 * 模型文件，装入前先用原生库实加载验兼容（格式不兼容即中止、
 * 保留旧模型），通过才整体换装并记录 identity。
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
    private const val BUFFER_SIZE = 32768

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

    private fun storeIdentity(context: Context, commit: String, asrSha: String, vadSha: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_MANIFEST_ID, "tinyasr:$commit:$asrSha:$vadSha")
        }
    }

    private fun storedCommit(context: Context): String? =
        storedIdentity(context)?.split(":")?.getOrNull(1)?.ifEmpty { null }

    suspend fun checkForUpdate(context: Context): ModelDownloader.UpdateCheckResult =
        withContext(Dispatchers.IO) {
            val latest = fetchLatestCommit()
            if (latest == null) {
                // 上游拉不到：未验证，不冒充已是最新
                return@withContext ModelDownloader.UpdateCheckResult.Unverified
            }
            announcedCommit = latest
            val installed = isInstalled()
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
                        // gunzip 落盘到 staging（C API 吃未压缩文件）
                        onExtract(index.toLong(), files.size.toLong())
                        gunzip(gz, File(staging, name.removeSuffix(".gz")))
                        gz.delete()
                    }
                    if (!isInstalled(staging)) return@withContext false
                    // 装入前实加载验兼容：新 commit 模型格式若与内置
                    // 原生库不兼容，在此中止、旧模型原样保留
                    val probe = runCatching {
                        TinyAsrJNI.loadModel(
                            File(staging, ASR_FILE).absolutePath,
                            File(staging, VAD_FILE).absolutePath,
                        )
                    }.getOrDefault(0L)
                    if (probe == 0L) {
                        Timber.e("tinyasr model load probe failed, keeping old model")
                        return@withContext false
                    }
                    TinyAsrJNI.freeModel(probe)
                    replaceDir(staging, App.tinyAsrModelDir)
                    storeIdentity(
                        context, commit,
                        shas.getValue(ASR_GZ), shas.getValue(VAD_GZ),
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

    /** 主地址 raw 直连，失败试 gh-proxy 镜像（完整性由钉死摘要/实加载锚定）。 */
    private suspend fun downloadFile(
        commit: String,
        name: String,
        target: File,
        onRead: (Long, Long) -> Unit,
    ): Boolean {
        val raw = "https://raw.githubusercontent.com/$OWNER/$REPO/$commit/models/$name"
        if (downloadOnce(raw, target, onRead)) return true
        Timber.w("tinyasr download failed on primary, retrying via mirror: %s", name)
        return downloadOnce("https://gh-proxy.org/$raw", target, onRead)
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
                if (total > MAX_FILE_BYTES) return@use false
                var downloaded = 0L
                var lastReported = 0L
                val coroutineContext = currentCoroutineContext()
                FileOutputStream(part).use { output ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            coroutineContext.ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            downloaded += count
                            if (downloaded > MAX_FILE_BYTES) return@use false
                            output.write(buffer, 0, count)
                            if (downloaded - lastReported >= 256 * 1024L) {
                                onRead(downloaded, total)
                                lastReported = downloaded
                            }
                        }
                    }
                    output.fd.sync()
                }
                onRead(downloaded, total)
                if (target.exists()) target.delete()
                part.renameTo(target)
            }
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Timber.w(e, "tinyasr download failed: %s", url)
            false
        }
    }

    private fun gunzip(source: File, target: File) {
        GZIPInputStream(source.inputStream().buffered()).use { input ->
            FileOutputStream(target).use { output ->
                input.copyTo(output, BUFFER_SIZE)
                output.fd.sync()
            }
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
