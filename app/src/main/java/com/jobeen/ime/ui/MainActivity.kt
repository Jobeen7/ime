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
import com.jobeen.ime.base.deeplink.DeepLinkRouter
import com.jobeen.ime.BuildConfig
import com.jobeen.ime.ImeApplication
import com.jobeen.ime.data.manager.KeyboardManager
import com.jobeen.ime.input.ImeInputMethodService

class MainActivity : ImeActivity() {
    override val dockIndex: Int get() = 1

    override val backToHomeOnBack: Boolean get() = true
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
            setupImeLauncher.launch(Intent(this, SetupActivity::class.java))
        }
    }

    private val setupImeLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        // debug 版：三星不允许 adb 改默认输入法，SetupActivity 返回 CANCELED
        // 时旧行为直接 finish() 本页 → 表现为「点开 jime 一闪就回桌面」。
        // 调试构建保留本页，配合 SetupActivity 的「跳过（调试用）」进主界面。
        if (result.resultCode != RESULT_OK && !BuildConfig.DEBUG) finish()
    }

    /**
     * 红条状态：从系统输入法设置读当前 IME（复用 isImeConfigured，不另写
     * 第二套判断）。onResume 刷新——用户在系统选择器切走/切回后回到
     * 设置页，红条立即跟上，不用重启应用。
     */
    private var imeConfiguredState = mutableStateOf(true)

    /** deep link 待导航页键（WO52 4.2）：MainScreen 消费后清掉。 */
    private var pendingDeepLinkPageKey = mutableStateOf<String?>(null)

    /**
     * jime:// 路由（WO52 4.2）：onCreate 与 onNewIntent 均走此处。
     * phrase 带 id 时直接起 PhraseActivity（EXTRA_PHRASE_ID）；
     * clipboard 带 id 时直接起 ClipboardActivity（EXTRA_CLIPBOARD_ID，
     * 落点到指定条目）；其余页键交 MainScreen 的 onOpenPage（与点按同一分发）。
     */
    private fun handleDeepLink(intent: Intent?) {
        val target = DeepLinkRouter.resolve(intent?.action, intent?.dataString) ?: return
        if (target.pageKey == "phrase") {
            val phraseIntent = Intent(this, PhraseActivity::class.java)
            target.params["id"]?.toLongOrNull()?.let { id ->
                phraseIntent.putExtra(PhraseActivity.EXTRA_PHRASE_ID, id)
            }
            startActivity(phraseIntent)
            return
        }
        if (target.pageKey == "clipboard") {
            val clipboardIntent = Intent(this, ClipboardActivity::class.java)
            target.params["id"]?.toLongOrNull()?.let { id ->
                clipboardIntent.putExtra(ClipboardActivity.EXTRA_CLIPBOARD_ID, id)
            }
            startActivity(clipboardIntent)
            return
        }
        pendingDeepLinkPageKey.value = target.pageKey
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // 点底栏「主页/设置」时重建一次，让底栏高亮跟着换（同一页只换选中态）。
        if (intent.hasExtra(ImeActivity.EXTRA_DOCK_INDEX)) {
            handleDeepLink(intent)
            recreate()
            return
        }
        handleDeepLink(intent)
    }

    override fun onResumeExtra() {
        imeConfiguredState.value = isImeConfigured()
    }

    /** 系统输入法选择器（红条点按动作；系统级弹窗，非应用内页面）。 */
    private fun showImePicker() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showInputMethodPicker()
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
        prefs.edit().putBoolean("post_notifications_requested", true).apply()
        postNotificationsLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onCreateBeforeContent(savedInstanceState: Bundle?) {
        requestPostNotificationsOnce()
        // C-L-12：只在全新创建时处理 deep link——重建（旋转等，
        // savedInstanceState 非空）时 intent 里仍是旧 deep link，
        // 再跑一次会二次跳转；新 intent 照常走 onNewIntent。
        if (savedInstanceState == null) handleDeepLink(intent)
        // 跟随系统主题的迁移已落到共享入口
        // KeyboardManager.Theme（getMode 读即迁移）：此处在
        // setContent 之前再显式迁一次，组合副作用不再留在
        // setContent 内；直启其它页不依赖本页也已迁完。
        KeyboardManager.Theme.migrateToSystem(this)
        imeConfiguredState.value = isImeConfigured()

        val initState = ImeApplication.getInstance().state.value
        if (initState != ImeApplication.AppState.Finished) {
            initLauncher.launch(Intent(this, InitActivity::class.java))
        } else if (!isImeConfigured() && !BuildConfig.DEBUG) {
            setupImeLauncher.launch(Intent(this, SetupActivity::class.java))
        }
    }

    /**
     * 设置页单页导航（S1 单源化）：入参为设置目录页键（见 catalogPages），
     * 分发到各 Activity；files 页走系统文件浏览（ACTION_VIEW
     * DocumentsContract）。未知键是开发期错误（主页只传目录键，
     * 深链已由路由层过滤），直接抛错、不静默跳过。
     */
    private fun openSettingsPage(pageKey: String) {
        SettingsRoutes.open(this, pageKey)
    }

    @Composable
    override fun Content() {
        // 深链待导航页键：旧 MainScreen 消费后清掉；合入玻璃后 MainScreen 已
        // 不再是导航宿主，改由本页在组合期消费——有键即打开目标页并清掉，
        // 否则 jime:// 深链只会落到设置主页、目标页永远打不开。
        val pendingKey = pendingDeepLinkPageKey.value
        LaunchedEffect(pendingKey) {
            if (pendingKey != null) {
                pendingDeepLinkPageKey.value = null
                openSettingsPage(pendingKey)
            }
        }
        // 设置页按上游 2.2.0：一张卡 3 行。FAB 栈（部署/同步）在主页，
        // 与上游一致——部署/同步是主页的悬浮动作，不属于设置。
        com.jobeen.ime.ui.screen.ReferenceSettingsScreen(onOpen = ::openSettingsPage)
    }

    private fun isImeConfigured(): Boolean {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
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
