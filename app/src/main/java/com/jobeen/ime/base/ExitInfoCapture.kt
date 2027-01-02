// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.base

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File

/**
 * 进程退出取证（2027-01-02 崩溃核查）：Java 崩溃有 CrashTrap 落盘，
 * 但 native 崩溃、ANR、LMK 杀、Go 致命错误都不产生 Java 崩溃文件，
 * 诊断包里只剩旧记录，无法定性。系统 ApplicationExitInfo（API 30+）
 * 记录本包各进程近期退出原因，下次启动尽早落盘到 crash/exit_info.txt，
 * 随诊断包导出；系统环形缓冲会被覆盖，故不能等导出时才查。
 * 只查自己包名，无需权限；全程 runCatching，失败不影响启动。
 */
object ExitInfoCapture {
    const val FILE_NAME = "exit_info.txt"
    private const val WATERMARK_FILE = "exit_info_watermark.txt"
    private const val MAX_LINES = 50

    /** 一条退出记录的纯数据形态（可单测格式化）。 */
    data class ExitRecord(
        val timestampMs: Long,
        val processName: String,
        val pid: Int,
        val reason: Int,
        val status: Int,
        val importance: Int,
        val pssKb: Long,
        val rssKb: Long,
        val description: String?,
    )

    internal fun reasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_UNKNOWN -> "UNKNOWN"
        ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_CRASH -> "CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
        ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
        ApplicationExitInfo.REASON_OTHER -> "OTHER"
        ApplicationExitInfo.REASON_FREEZER -> "FREEZER"
        else -> "REASON_$reason"
    }

    internal fun formatRecord(r: ExitRecord): String = buildString {
        append(r.timestampMs)
        append(" process=").append(r.processName)
        append(" pid=").append(r.pid)
        append(" reason=").append(reasonName(r.reason))
        append(" status=").append(r.status)
        append(" importance=").append(r.importance)
        append(" pssKb=").append(r.pssKb)
        append(" rssKb=").append(r.rssKb)
        r.description?.takeIf { it.isNotBlank() }?.let {
            append(" desc=").append(it.replace('\n', ' ').take(200))
        }
    }

    /** 启动时调用（IO 线程）：把水位之后的新退出记录追加落盘。 */
    fun capture(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching {
            val filesDir = context.filesDir ?: return
            val dir = CrashTrap.crashDir(filesDir).apply { mkdirs() }
            val watermarkFile = File(dir, WATERMARK_FILE)
            val watermark = watermarkFile.takeIf { it.isFile }
                ?.readText()?.trim()?.toLongOrNull() ?: 0L
            val am = context.getSystemService(ActivityManager::class.java) ?: return
            val infos = am.getHistoricalProcessExitReasons(context.packageName, 0, 10)
            val fresh = infos
                .filter { it.timestamp > watermark }
                .sortedBy { it.timestamp }
            if (fresh.isEmpty()) return
            val out = File(dir, FILE_NAME)
            val lines = buildList {
                if (out.isFile) addAll(out.readLines())
                fresh.forEach { info ->
                    add(
                        formatRecord(
                            ExitRecord(
                                timestampMs = info.timestamp,
                                processName = info.processName ?: "?",
                                pid = info.pid,
                                reason = info.reason,
                                status = info.status,
                                importance = info.importance,
                                pssKb = info.pss,
                                rssKb = info.rss,
                                description = info.description,
                            ),
                        ),
                    )
                }
            }.takeLast(MAX_LINES)
            out.writeText(lines.joinToString("\n") + "\n")
            watermarkFile.writeText(fresh.maxOf { it.timestamp }.toString())
        }
    }
}
