package com.jobeen.ime.ui

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jobeen.ime.base.util.appScope
import com.jobeen.ime.data.manager.EngineDeployState
import com.jobeen.ime.engine.rime.daemon.RimeDaemon
import com.jobeen.ime.engine.rime.daemon.RimeSession
import com.jobeen.ime.ui.screen.HomeHubScreen

/**
 * 主页宿主：FAB 栈（部署 / 同步）挂在这里。
 *
 * 位置与上游一致——上游 `MainScreen` 就是主页，那段「辅助触控式悬浮钮」
 * 一直是主页的悬浮动作，不是设置页的。几何与手感见
 * [com.jobeen.ime.ui.screen.PrismFabOverlay]（照抄上游源码）。
 */
class HomeActivity : ImeActivity() {
    override val dockIndex: Int get() = 0

    // FAB 会话：按名共享，复用引擎，不随本页销毁而停引擎。
    // 运行状态不本地持有：部署订阅 EngineDeployState.running，
    // 同步订阅 FabSyncState.running（进程级，多处 Activity 共用）。
    private var fabSession: RimeSession? = null

    private fun fabSession(): RimeSession =
        fabSession ?: RimeDaemon.createSession(FAB_SESSION_NAME).also { fabSession = it }

    @Composable
    override fun Content() {
        val deployRunning by EngineDeployState.running.collectAsStateWithLifecycle()
        val syncRunning by FabSyncState.running.collectAsStateWithLifecycle()
        HomeHubScreen(
            onOpen = { key -> openPage(key) },
            showFab = true,
            deployRunning = deployRunning,
            syncRunning = syncRunning,
            // 与 RIME 页同口径：走引擎统一部署路径，不直连会话 deploy()
            // （会打断进行中的切换部署编译）。
            onDeploy = { FabActions.deploy(this@HomeActivity, appScope) },
            onSync = {
                FabActions.sync(
                    this@HomeActivity,
                    appScope,
                    sessionProvider = { fabSession() },
                    onNotConfigured = {
                        startActivity(
                            Intent(this@HomeActivity, UserDictActivity::class.java),
                        )
                    },
                )
            },
        )
    }

    private fun openPage(key: String) {
        SettingsRoutes.open(this, key)
    }

    private companion object {
        const val FAB_SESSION_NAME = "home-fab"
    }
}
