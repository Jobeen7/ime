package com.jobeen.ime.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jobeen.ime.base.deeplink.DeepLinkRouter
import com.jobeen.ime.base.util.appScope
import com.jobeen.ime.BuildConfig
import com.jobeen.ime.ImeApplication
import com.jobeen.ime.data.manager.EngineDeployState
import com.jobeen.ime.data.manager.KeyboardManager
import com.jobeen.ime.engine.rime.daemon.RimeDaemon
import com.jobeen.ime.engine.rime.daemon.RimeSession
import com.jobeen.ime.input.ImeInputMethodService
import com.jobeen.ime.ui.screen.ReferenceSettingsScreen

/**
 * 主页宿主（原设置页，2026-12-08 改名「主页」）：旧主页的「输入方案」
 * 「键盘皮肤」已并入本页，FAB 栈（部署／同步）也随之搬到本页顶层——
 * 原来主页顶层的位置，功能与展开／收起行为不变。
 *
 * FAB 会话：按名共享，复用引擎，不随本页销毁而停引擎。
 * 运行状态不本地持有：部署订阅 EngineDeployState.running，
 * 同步订阅 FabSyncState.running（进程级，多处 Activity 共用）。
 */
class MainActivity : ImeActivity() {
    override val dockIndex: Int get() = 0

    private var fabSession: RimeSession? = null

    private fun fabSession(): RimeSession =
        fabSession ?: RimeDaemon.createSession(FAB_SESSION_NAME).also { fabSession = it }
    private val initLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        // U-S6：初始化超时点“退出”回 RESULT_CANCELED 时，旧代码不看
        // resultCode、照常打开主页——引擎未就绪却提供部署／同步入口。
        // 未完成即关本页（重进应用会再次等初始化），不再当作已完成。
        if (result.resultCode != RESULT_OK) {
            finish()
            return@registerForActivityResult
        }
        // debug：三星不允许 adb 改默认输入法，Setup 页会与主界面来回弹；
        // 调试构建直接跳过该引导（配合 SetupActivity 的跳过入口）。
        if (!isImeConfigured() && !BuildConfig.DEBUG) {
            // 引导未完：深链继续等 Setup 返回后再消费。
            setupImeLauncher.launch(Intent(this, SetupActivity::class.java))
        } else {
            guidePending.value = false
        }
    }

    private val setupImeLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        // debug 版：三星不允许 adb 改默认输入法，SetupActivity 返回 CANCELED
        // 时旧行为直接 finish() 本页 → 表现为「点开 jime 一闪就回桌面」。
        // 调试构建保留本页，配合 SetupActivity 的「跳过（调试用）」进主界面。
        if (result.resultCode != RESULT_OK && !BuildConfig.DEBUG) {
            finish()
        } else {
            guidePending.value = false
        }
    }

    /**
     * deep link 待导航目标（WO52 4.2）：页键＋query 参数整份保留，
     * Content() 的 LaunchedEffect 消费后清掉。参数不丢弃——符号
     * 深链靠 action 参数定种类（2026-12-16 核查）。
     */
    private var pendingDeepLink = mutableStateOf<DeepLinkRouter.Target?>(null)
    private var rimeRequest = mutableStateOf(0)

    /**
     * 引导（Init／Setup）未完成标记：冷启动深链先记下目标，
     * 引导页在栈顶期间不消费、不把目标页压到引导页之上；
     * 引导完成返回本页后才打开目标（2026-12-16 核查）。
     */
    private var guidePending = mutableStateOf(false)

    /**
     * jime:// 路由（WO52 4.2）：onCreate 与 onNewIntent 均走此处。
     * 敏感页（剪贴板／常用语等）已由 DeepLinkRouter 在出口统一
     * 拦下、永不返回，此处不设特例分支；目标记入 pendingDeepLink，
     * 由 Content() 的 LaunchedEffect 在引导完成后消费、
     * 经 openSettingsPage 打开（与点按同一分发）。
     */
    private fun handleDeepLink(intent: Intent?) {
        val target = DeepLinkRouter.resolve(intent?.action, intent?.dataString) ?: return
        pendingDeepLink.value = target
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // m20：只路由深链，不重建本页——旧分支在 handleDeepLink 后又
        // recreate()，深链会同时启动新 Activity 并重建 MainActivity；
        // 底栏高亮重对齐由 ImeActivity.onResume
        // 的 resumeTick++ 覆盖，重建是多余的。
        handleDeepLink(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_RIME, false)) rimeRequest.value++
    }

    // POST_NOTIFICATIONS 申请（WO52 13.1）：Android 13+ 运行时申请，
    // 每安装只问一次；拒绝不拦任何功能，完成通知静默（见
    // NotificationChannels 降级行为），前台服务照常跑。
    private val postNotificationsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* 结果只决定通知能否发出，不影响任何功能，不再提示 */ }

    private fun requestPostNotificationsOnce() {
        if (!com.jobeen.ime.base.notify.NotificationChannels.isPermissionRequired()) return
        if (com.jobeen.ime.base.notify.NotificationChannels.isPostNotificationsGranted(this)) return
        val prefs = getSharedPreferences("notif_permission", Context.MODE_PRIVATE)
        if (prefs.getBoolean("post_notifications_requested", false)) return
        postNotificationsLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        prefs.edit().putBoolean("post_notifications_requested", true).apply()
    }

    override fun onCreateBeforeContent(savedInstanceState: Bundle?) {
        requestPostNotificationsOnce()
        // C-L-12：只在全新创建时处理 deep link——重建（旋转等，
        // savedInstanceState 非空）时 intent 里仍是旧 deep link，
        // 再跑一次会二次跳转；新 intent 照常走 onNewIntent。
        if (savedInstanceState == null) {
            handleDeepLink(intent)
            if (intent.getBooleanExtra(EXTRA_OPEN_RIME, false)) rimeRequest.value++
        }
        // 跟随系统主题的迁移已落到共享入口
        // KeyboardManager.Theme（getMode 读即迁移）：此处在
        // setContent 之前再显式迁一次，组合副作用不再留在
        // setContent 内；直启其它页不依赖本页也已迁完。
        KeyboardManager.Theme.migrateToSystem(this)

        val initState = ImeApplication.getInstance().state.value
        if (initState != ImeApplication.AppState.Finished) {
            guidePending.value = true
            initLauncher.launch(Intent(this, InitActivity::class.java))
        } else if (!isImeConfigured() && !BuildConfig.DEBUG) {
            guidePending.value = true
            setupImeLauncher.launch(Intent(this, SetupActivity::class.java))
        }
    }

    /**
     * 设置页单页导航（S1 单源化）：入参为设置页键（深链键见 catalogPageKeys），
     * 分发到各 Activity；files 页走系统文件浏览（ACTION_VIEW
     * DocumentsContract）。未知键由 SettingsRoutes 记一条日志后忽略、
     * 不抛错（主页传 HubRow 键，深链已由路由层过滤）。
     */
    private fun openSettingsPage(
        pageKey: String,
        params: Map<String, String> = emptyMap(),
    ) {
        if (pageKey == "rime") rimeRequest.value++ else SettingsRoutes.open(this, pageKey, params)
    }

    @Composable
    override fun Content() {
        // 深链待导航页键：旧 MainScreen 消费后清掉；合入玻璃后 MainScreen 已
        // 不再是导航宿主，改由本页在组合期消费——有键即打开目标页并清掉，
        // 否则 jime:// 深链只会落到设置主页、目标页永远打不开。
        val pendingTarget = pendingDeepLink.value
        val waitingGuide = guidePending.value
        LaunchedEffect(pendingTarget, waitingGuide) {
            // 引导未完不消费：目标页不能压到 Init／Setup 之上
            // 绕过引导；引导完成 guidePending 清零后本效应重跑。
            if (pendingTarget != null && !waitingGuide) {
                pendingDeepLink.value = null
                openSettingsPage(pendingTarget.pageKey, pendingTarget.params)
            }
        }
        // 主页（原设置页改名）：FAB 栈（部署／同步）挂在本页顶层，
        // 即旧主页顶层的位置；空白处点按收起扇出（见 ReferenceSettingsScreen）。
        val deployRunning by EngineDeployState.running.collectAsStateWithLifecycle()
        val syncRunning by FabSyncState.running.collectAsStateWithLifecycle()
        ReferenceSettingsScreen(
            onOpen = ::openSettingsPage,
            showFab = true,
            rimeRequest = rimeRequest.value,
            deployRunning = deployRunning,
            syncRunning = syncRunning,
            // 与 RIME 页同口径：走引擎统一部署路径，不直连会话 deploy()
            // （会打断进行中的切换部署编译）。
            onDeploy = { FabActions.deploy(this@MainActivity, appScope) },
            onSync = {
                FabActions.sync(
                    this@MainActivity,
                    appScope,
                    sessionProvider = { fabSession() },
                    onNotConfigured = {
                        startActivity(
                            Intent(this@MainActivity, UserDictActivity::class.java),
                        )
                    },
                )
            },
        )
    }

    companion object {
        private const val FAB_SESSION_NAME = "home-fab"
        const val EXTRA_OPEN_RIME = "open_rime"
    }

    private fun isImeConfigured(): Boolean {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager ?: return false
        val ourComponent = ComponentName(this, ImeInputMethodService::class.java)
        val isEnabled = imm.enabledInputMethodList.any {
            it.packageName == ourComponent.packageName && it.serviceName == ourComponent.className
        }
        val currentId =
            Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        val ourId = ourComponent.flattenToShortString()
        return isEnabled && currentId == ourId
    }
}
