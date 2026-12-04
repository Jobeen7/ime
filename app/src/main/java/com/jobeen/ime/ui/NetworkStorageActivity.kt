package com.jobeen.ime.ui

import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.lifecycle.lifecycleScope
import com.jobeen.ime.R
import com.jobeen.ime.base.util.ToastUtil
import com.jobeen.ime.engine.rime.daemon.RimeDaemon
import com.jobeen.ime.engine.rime.daemon.RimeSession
import com.jobeen.ime.engine.rime.data.userdict.PeriodicSyncPrefs
import com.jobeen.ime.engine.rime.data.userdict.PeriodicSyncScheduler
import com.jobeen.ime.engine.rime.data.userdict.RemoteTransferEvents
import com.jobeen.ime.engine.rime.data.userdict.RemoteTransferKind
import com.jobeen.ime.engine.rime.data.userdict.RemoteTransferService
import com.jobeen.ime.engine.rime.data.userdict.RemoteTransferStatus
import com.jobeen.ime.engine.rime.data.userdict.UserDictPrefs
import com.jobeen.ime.engine.rime.data.userdict.WebDavSync
import com.jobeen.ime.error.DeepErrorMapper
import com.jobeen.ime.ui.screen.NetworkStorageScreen
import com.jobeen.ime.ui.screen.NetworkStorageUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * 网络存储页（v5 屏 9）：WebDAV 服务器设置＋上传／下载＋后台定期同步。
 *
 * 接线从 UserDictActivity 原文搬来（保存／测试连接／上传／下载／定期同步／
 * 传输事件观察），行为与偏好键不动；上传／下载走前台服务
 * RemoteTransferService（内调 WebDavSync 的 upload／download），与用户词典页
 * 的 WO52 4.5 路径一致。上传／下载目标取词典列表首个词典（与
 * UserDictActivity 的 selectedDict 口径一致）。
 *
 * 注意：状态直接持在 Activity 字段（无 ViewModel）：旋转重建会丢进行中的
 * busy 横幅（传输本身在前台服务里不受影响，终端态经事件重放仍会弹结果）；
 * UserDictActivity 的 C-L-42（SavedStateHandle 记 busy＋runId）未搬过来，
 * 待后续补齐。
 *
 * 导航键 "network" 的分发与 manifest 由 hub 工人接。
 */
class NetworkStorageActivity : ImeActivity() {

    private val uiState = NetworkStorageUiState()
    private var session: RimeSession? = null
    private var currentDict: String? = null
    private var loadJob: Job? = null

    override fun onCreateBeforeContent(savedInstanceState: Bundle?) {
        uiState.webdavServer = UserDictPrefs.server
        uiState.webdavUsername = UserDictPrefs.username
        uiState.webdavPassword = UserDictPrefs.password
        uiState.webdavSyncPath = UserDictPrefs.syncPath
        uiState.lastUpload = UserDictPrefs.lastUploadTime
        uiState.lastDownload = UserDictPrefs.lastDownloadTime
        refreshPeriodicSyncState()
        // 强制停止后持久任务不再唤醒：开关仍开着但任务丢了时，在此补调度
        if (PeriodicSyncPrefs.enabled && !PeriodicSyncScheduler.isScheduled(this)) {
            PeriodicSyncScheduler.schedule(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadDictList()
        observeRemoteTransfer()
    }

    @Composable
    override fun Content() {
        NetworkStorageScreen(
            state = uiState,
            onBack = { finish() },
            onSaveWebDav = { server, username, password, syncPath ->
                UserDictPrefs.server = server
                UserDictPrefs.username = username
                UserDictPrefs.password = password
                UserDictPrefs.syncPath = syncPath
                uiState.webdavServer = UserDictPrefs.server
                uiState.webdavUsername = UserDictPrefs.username
                uiState.webdavPassword = UserDictPrefs.password
                uiState.webdavSyncPath = UserDictPrefs.syncPath
                ToastUtil.showToast(getString(R.string.user_dict_saved))
            },
            onUpload = { doUpload() },
            onDownload = { doDownload() },
            onTestConnection = { doTestConnection() },
            onPickRemoteFile = { file ->
                uiState.remoteFiles = null
                currentDict?.let { doDownloadFile(it, file) }
            },
            onDismissRemoteFiles = { uiState.remoteFiles = null },
            onDismissNotice = { uiState.noticeMessage = null },
            onPeriodicSyncEnabledChange = { enabled ->
                PeriodicSyncPrefs.enabled = enabled
                uiState.periodicSyncEnabled = enabled
                if (enabled) {
                    PeriodicSyncScheduler.schedule(this@NetworkStorageActivity)
                } else {
                    PeriodicSyncScheduler.cancel(this@NetworkStorageActivity)
                }
                ToastUtil.showToast(
                    if (enabled) getString(R.string.user_dict_periodic_on) else getString(R.string.user_dict_periodic_off)
                )
            },
            onPeriodicIntervalChange = { hours ->
                PeriodicSyncPrefs.intervalHours = hours
                uiState.periodicIntervalHours = hours
                if (PeriodicSyncPrefs.enabled) {
                    PeriodicSyncScheduler.schedule(this@NetworkStorageActivity)
                }
            },
        )
    }

    override fun onResumeExtra() {
        if (currentDict == null) {
            loadDictList()
        }
        // 后台任务可能在外跑过：回来时刷新上次同步／上传／下载显示
        refreshPeriodicSyncState()
        uiState.lastUpload = UserDictPrefs.lastUploadTime
        uiState.lastDownload = UserDictPrefs.lastDownloadTime
    }

    override fun onDestroy() {
        super.onDestroy()
        // 配置变化（旋转等）重建时跳过销毁：会话按名共享且无持有者计数，
        // 新实例正用着同名会话，此处销毁会让新界面拿到失效会话
        if (!isChangingConfigurations) {
            // U-M2：在途作业先落定再销毁会话（与 UserDictActivity 同式）。
            val inFlight = lifecycleScope.coroutineContext[Job]?.children?.toList().orEmpty()
            CoroutineScope(Dispatchers.IO).launch {
                inFlight.joinAll()
                runCatching { RimeDaemon.destroySession(SESSION_NAME) }
            }
        }
        session = null
    }

    /**
     * 订阅手动传输结果（WO52 4.5，UserDictActivity.observeRemoteTransfer 原文）：
     * 上传／下载改走前台服务，结果经 RemoteTransferEvents 回传；终端态只消费一次
     * （consumeIfNewTerminal 防旋转重建后重复弹 Toast），Toast／失败提示口径
     * 与原来直调 WebDavSync 时一致。
     */
    private fun observeRemoteTransfer() {
        lifecycleScope.launch {
            RemoteTransferEvents.state.collect { state ->
                val done = state ?: return@collect
                if (done.status == RemoteTransferStatus.RUNNING) {
                    return@collect
                }
                // 过期终端态（发出超过 60 秒，多半是上次打开本页
                // 时留下的）不再弹结果，只消费新鲜的一次。
                if (System.currentTimeMillis() - done.postedAtMs > 60_000L) return@collect
                if (!RemoteTransferEvents.consumeIfNewTerminal(done)) return@collect
                setIdle()
                when (done.kind) {
                    RemoteTransferKind.UPLOAD -> {
                        uiState.lastUpload = UserDictPrefs.lastUploadTime
                        if (done.status == RemoteTransferStatus.SUCCESS) {
                            ToastUtil.showToast(
                                getString(
                                    R.string.user_dict_uploaded_count,
                                    done.count ?: 0,
                                    WebDavSync.remoteFileName(done.dict),
                                ),
                            )
                        } else {
                            showNotice(
                                getString(R.string.user_dict_op_failed_title),
                                done.error ?: "",
                            )
                        }
                    }
                    RemoteTransferKind.DOWNLOAD -> {
                        uiState.lastDownload = UserDictPrefs.lastDownloadTime
                        if (done.status == RemoteTransferStatus.SUCCESS) {
                            val count = done.count ?: 0
                            ToastUtil.showToast(
                                if (count == 0) {
                                    getString(R.string.user_dict_no_words_in_file)
                                } else {
                                    getString(R.string.user_dict_downloaded_imported, count)
                                },
                            )
                        } else {
                            showNotice(
                                getString(R.string.user_dict_op_failed_title),
                                done.error ?: "",
                            )
                        }
                    }
                }
            }
        }
    }

    /** 后台定期同步状态 → 界面状态（开关／间隔／上次结果） */
    private fun refreshPeriodicSyncState() {
        uiState.periodicSyncEnabled = PeriodicSyncPrefs.enabled
        uiState.periodicIntervalHours = PeriodicSyncPrefs.intervalHours
        uiState.lastPeriodicSync = PeriodicSyncPrefs.lastSyncTime
        uiState.lastPeriodicSyncOk = PeriodicSyncPrefs.lastSyncOk
    }

    private fun loadDictList() {
        // 失败不锁死：取表异常只弹提示、上传／下载保持不可点；
        // 切后台再回来时 onResumeExtra 会重载。
        loadJob?.cancel()
        loadJob = lifecycleScope.launch(Dispatchers.IO) {
            try {
                val s = RimeDaemon.createSession(SESSION_NAME)
                session = s
                val ready = withTimeoutOrNull(60_000L) {
                    s.runOnReady { }
                    true
                }
                if (ready != true) {
                    throw IllegalStateException("Rime 启动超时")
                }
                val dicts = s.runOnReady { getUserDictList() }
                withContext(Dispatchers.Main) {
                    currentDict = dicts.firstOrNull()
                    uiState.canTransfer = currentDict != null
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // 被新一次加载取代的旧加载：不置失败态、不弹提示。
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Failed to load user dict list")
                withContext(Dispatchers.Main) {
                    ToastUtil.showToast(getString(R.string.user_dict_list_failed))
                }
            }
        }
    }

    private fun showNotice(title: String, message: String) {
        uiState.noticeTitle = title
        uiState.noticeMessage = message
    }

    private fun doUpload() {
        val dict = currentDict ?: return
        if (!UserDictPrefs.isConfigured()) {
            ToastUtil.showToast(getString(R.string.user_dict_not_configured))
            return
        }
        // WO52 4.5：上传走前台服务；结果经 RemoteTransferEvents
        // 回 observeRemoteTransfer，Toast 口径不变。
        setBusy(getString(R.string.user_dict_uploading))
        RemoteTransferService.startUpload(this, dict)
    }

    private fun doDownload() {
        val dict = currentDict ?: return
        if (!UserDictPrefs.isConfigured()) {
            ToastUtil.showToast(getString(R.string.user_dict_not_configured))
            return
        }
        // 先列出服务器上的备份文件：电脑端（万象 base，wanxiang）与手机端
        // （lite/T9，wanxiang_lite）词典名不同，需让用户选择下载哪一个
        setBusy(getString(R.string.user_dict_fetching_files))
        lifecycleScope.launch {
            val listResult = WebDavSync.listRemoteFiles()
            listResult
                .onSuccess { files ->
                    setIdle()
                    when {
                        files.isEmpty() ->
                            ToastUtil.showToast(getString(R.string.user_dict_remote_empty))
                        files.size == 1 ->
                            doDownloadFile(dict, files[0])
                        else ->
                            uiState.remoteFiles = files
                    }
                }
                .onFailure { e ->
                    // 取消不是失败（S-M1）：不报提示、不走同名文件回退。
                    if (DeepErrorMapper.isCancellation(e)) {
                        setIdle()
                        return@onFailure
                    }
                    val code = (e as? WebDavSync.WebDavHttpException)?.httpCode
                    if (code == 403 || code == 404) {
                        // 同步目录本身不可用，此时再去 GET 同名文件注定也是 403/404，
                        // 直接把目录问题告诉用户，不做无意义的回退
                        setIdle()
                        Timber.w(e, "WebDAV sync dir unavailable")
                        showNotice(getString(R.string.user_dict_op_failed_title), DeepErrorMapper.userMessage(this@NetworkStorageActivity, e))
                    } else {
                        // 某些 WebDAV 服务器不支持 PROPFIND，回退到同名文件直接下载
                        Timber.w(e, "List remote files failed, fallback to same-name download")
                        doDownloadFile(dict, WebDavSync.remoteFileName(dict))
                    }
                }
        }
    }

    private fun doTestConnection() {
        if (!UserDictPrefs.isConfigured()) {
            ToastUtil.showToast(getString(R.string.user_dict_not_configured))
            return
        }
        setBusy(getString(R.string.user_dict_testing_connection))
        lifecycleScope.launch {
            val result = WebDavSync.testConnection()
            setIdle()
            result
                .onSuccess {
                    val dir = UserDictPrefs.syncDirUrl()
                    showNotice(getString(R.string.user_dict_test_ok), getString(R.string.user_dict_test_dir, dir))
                }
                .onFailure {
                    // 取消不是失败（S-M1）：不报失败提示。
                    if (DeepErrorMapper.isCancellation(it)) return@onFailure
                    Timber.w(it, "WebDAV test connection failed")
                    showNotice(getString(R.string.user_dict_op_failed_title), DeepErrorMapper.userMessage(this@NetworkStorageActivity, it))
                }
        }
    }

    private fun doDownloadFile(dict: String, remoteFile: String) {
        // WO52 4.5：下载走前台服务；结果经 RemoteTransferEvents
        // 回 observeRemoteTransfer，Toast 口径不变。
        setBusy(getString(R.string.user_dict_downloading_from, remoteFile))
        RemoteTransferService.startDownload(this, dict, remoteFile)
    }

    private fun setBusy(message: String) {
        uiState.busyMessage = message
        uiState.busy = true
    }

    private fun setIdle() {
        uiState.busy = false
        uiState.busyMessage = ""
    }

    companion object {
        private const val SESSION_NAME = "network-storage"
    }
}
