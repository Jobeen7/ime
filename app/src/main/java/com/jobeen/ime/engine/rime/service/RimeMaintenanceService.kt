// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.engine.rime.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.jobeen.ime.engine.EngineFactory
import com.jobeen.ime.engine.RimeEngine
import com.jobeen.ime.engine.rime.daemon.RimeDaemon
import com.jobeen.ime.engine.rime.data.CrossProcessUserDataLock
import com.jobeen.ime.engine.rime.data.DataManager
import kotlinx.coroutines.runBlocking

/**
 * 部署/同步 Service（WO52 3.1b）：与引擎同在应用进程，
 * 对调用方暴露 [IRimeService] Binder 面，执行体即既有路径
 * （[RimeMaintenanceOps]），不另写第二套部署/同步逻辑。
 * 应用进程部署/同步入口（FabActions）经
 * [RimeMaintenanceClient] 调用，绑定失败时回落直调。
 *
 * 进程模型（2027-01-01 诊断包实证后定死）：本服务不得跑
 * 独立进程。曾跑 `:ime` 进程、两进程各起一份引擎共用同一
 * 用户目录，部署进程打开 wanxiang.userdb 后引擎会话不销、
 * LevelDB 独占锁不释放，主进程 WebDAV 同步导出恒失败
 * （码 -4）、四端合并中止；反之键盘先打开时部署进程的
 * 用户词同步同样打不开。引擎在应用进程，维护必须同进程
 * 共用同一词库句柄池。互斥由 [CrossProcessUserDataLock]
 * （userDataDir 下的 `.maintenance.lock`，进程内可重入）
 * 与执行体单飞守门承担：部署／同步与方案导入／更新进
 * 事务前先取锁，锁被占报 Busy。远端部署成功后调用方经
 * reload() 收敛本进程引擎。
 */
class RimeMaintenanceService : Service() {

    private val executor: RimeMaintenanceExecutor by lazy {
        RimeMaintenanceExecutor(
            ops = EngineRimeMaintenanceOps(),
            deployTimeoutMs = maintenanceDeployTimeout(applicationContext),
            lockDir = DataManager.userDataDir,
        )
    }

    private val binder = object : IRimeService.Stub() {
        // Binder 线程上阻塞直至完成（部署可达数十分钟）；单飞
        // 守门在 executor 内，并发进入者立即返回 Busy（AIDL 只传
        // Boolean：忙与失败在远端都落为 false，客户端先查 isBusy()
        // 区分，见 RimeMaintenanceClient）。
        override fun deploy(): Boolean =
            runBlocking { executor.deploy() == MaintenanceResult.Success }
        override fun syncUserData(): Boolean =
            runBlocking { executor.syncUserData() == MaintenanceResult.Success }
        override fun isBusy(): Boolean = executor.isBusy()
    }

    override fun onCreate() {
        super.onCreate()
        ensureEngine()
    }

    override fun onBind(intent: Intent): IBinder = binder

    /**
     * 服务销毁时销维护会话（B-X-1）：同步用的 `rime-maintenance`
     * 会话只在同步时建、从不销，服务死后残留会话会拖住 Rime 实例
     * 不 finalize；此处补 [RimeDaemon.destroySession]，会话已销
     * 时为空操作。引擎自身的输入会话不受影响（名不同；会话表空
     * 时才 finalize，而输入会话仍在表内）。
     */
    override fun onDestroy() {
        runCatching {
            RimeDaemon.destroySession(EngineRimeMaintenanceOps.MAINTENANCE_SESSION_NAME)
        }
        super.onDestroy()
    }

    /**
     * 建引擎：与引擎同进程，通常 AppStartup 已建好、此处
     * 复用；未建时自建（冷启动直达部署入口）。资源解压
     * （resource.zip → shared/）由 AppStartup 负责。
     */
    private fun ensureEngine() {
        if (EngineFactory.current() != null) return
        val engine = EngineFactory.switchTo(applicationContext, RimeEngine::class)
        engine.initialize(applicationContext)
    }
}
