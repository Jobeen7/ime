// SPDX-License-Identifier: GPL-3.0-only

package com.jobeen.ime

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 维护服务进程模型（2027-01-01 诊断包实证）：部署服务若跑在
 * 独立进程，两进程各起一份引擎抢同一 wanxiang.userdb 的
 * LevelDB 独占锁——部署进程打开后不释放，主进程同步导出
 * 恒失败（码 -4），用户词四端合并中止。引擎在主进程，
 * 维护服务必须同进程共用同一词库句柄池。
 */
class MaintenanceServiceProcessTest {

    private fun manifest(): String {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(6) {
            val current = dir ?: return@repeat
            val candidate = File(current, "app/src/main/AndroidManifest.xml")
            if (candidate.isFile) return candidate.readText()
            dir = current.parentFile
        }
        error("找不到 AndroidManifest.xml")
    }

    @Test
    fun `维护服务与引擎同进程不抢用户词库锁`() {
        val text = manifest()
        val serviceStart = text.indexOf("RimeMaintenanceService")
        assertTrue("清单须声明维护服务", serviceStart >= 0)
        val serviceBlock = text.substring(serviceStart, text.indexOf("/>", serviceStart))
        assertFalse(
            "维护服务不得声明独立进程：两进程抢 LevelDB 锁致同步导出码 -4",
            serviceBlock.contains("android:process"),
        )
    }
}
