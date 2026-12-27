package com.jobeen.ime.skin.diag

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.jobeen.ime.data.manager.KeyboardManager

/**
 * 「诊断模式」开关（详设十三.6）：开启后 [DiagLog] 的 DEBUG 级条目
 * 才落盘；默认关闭、只记 INFO 及以上。偏好与键盘设置同文件
 * （[KeyboardManager.PREFS_NAME]），键名自带 skin.diag 前缀隔离。
 *
 * 读口径走进程内缓存：isDiagnosticMode 在按键热路径上被查
 * （KeyView 键面日志门、DiagLog 每条 DEBUG 的门），此前每次都
 * getSharedPreferences＋读表。首次读时装载并注册变更监听，
 * 此后只读 volatile 缓存；写入（setDiagnosticMode 或同文件
 * 其他写口）经监听同步缓存，口径不变。
 */
object DiagPrefs {
    internal const val KEY_DIAGNOSTIC_MODE = "skin.diag.diagnostic_mode"

    @Volatile
    private var cached: Boolean? = null

    /** 变更监听强引用（SharedPreferences 只弱引用监听器，须自持）。 */
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    /** 诊断偏好文件（PerfMonitor 的门控监听与本开关共用同一文件与键）。 */
    fun prefs(context: Context): android.content.SharedPreferences =
        context.getSharedPreferences(KeyboardManager.PREFS_NAME, Context.MODE_PRIVATE)

    fun isDiagnosticMode(context: Context): Boolean {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val prefs = prefs(context)
            val value = prefs.getBoolean(KEY_DIAGNOSTIC_MODE, false)
            val changeListener =
                SharedPreferences.OnSharedPreferenceChangeListener { changed, key ->
                    // key==null 是 clear() 全清回调，缓存同样要同步。
                    if (key == null || key == KEY_DIAGNOSTIC_MODE) {
                        cached = changed.getBoolean(KEY_DIAGNOSTIC_MODE, false)
                    }
                }
            listener = changeListener
            prefs.registerOnSharedPreferenceChangeListener(changeListener)
            cached = value
            return value
        }
    }

    fun setDiagnosticMode(context: Context, enabled: Boolean) {
        cached = enabled
        context.getSharedPreferences(KeyboardManager.PREFS_NAME, Context.MODE_PRIVATE).edit {
            putBoolean(KEY_DIAGNOSTIC_MODE, enabled)
        }
    }
}
