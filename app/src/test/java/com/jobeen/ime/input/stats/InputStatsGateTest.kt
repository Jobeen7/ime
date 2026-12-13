// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.input.stats

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.jobeen.ime.input.keyboard.key.KeyboardAction
import java.util.Calendar
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * M3：输入统计总开关回归——此前 KEY_STATS_ENABLED 只有读方
 * （InputStats.kt:223 读、:225-226 监听），唯一 setter 是仅改内存的
 * 测试版，生产上统计永远关不掉。本文件钉死生产写入路径：
 * 设置页开关 → [InputStats.setStatsEnabled]（Context 版）→ 写偏好
 * [InputStats.KEY_STATS_ENABLED] 并刷新缓存；关时不再记录、已有数据
 * 仍可看；再开恢复记录。FakePrefs 沿用仓内既有内存偏好套路
 * （KeyboardManagerMigrationTest 等），另加监听触发以覆盖
 * [InputStats.bindStatsGate] 的监听刷新路径。
 */
class InputStatsGateTest {

    /** 内存版 SharedPreferences（JUnit-only、无 Robolectric/Mockito）。 */
    private class FakePrefs : SharedPreferences {
        val values = mutableMapOf<String, Any?>()
        private val listeners =
            mutableSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()

        override fun getAll(): Map<String, *> = values.toMap()
        override fun getString(key: String, defValue: String?): String? =
            values[key] as? String ?: defValue
        override fun getStringSet(key: String, defValues: Set<String>?): Set<String>? =
            @Suppress("UNCHECKED_CAST") (values[key] as? Set<String> ?: defValues)
        override fun getInt(key: String, defValue: Int): Int = values[key] as? Int ?: defValue
        override fun getLong(key: String, defValue: Long): Long =
            values[key] as? Long ?: defValue
        override fun getFloat(key: String, defValue: Float): Float =
            values[key] as? Float ?: defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean =
            values[key] as? Boolean ?: defValue
        override fun contains(key: String): Boolean = key in values
        override fun edit(): SharedPreferences.Editor = FakeEditor()
        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener,
        ) {
            listeners += listener
        }
        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener,
        ) {
            listeners -= listener
        }

        private inner class FakeEditor : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            override fun putString(k: String, v: String?) = apply { pending[k] = v }
            override fun putStringSet(k: String, v: Set<String>?) = apply { pending[k] = v }
            override fun putInt(k: String, v: Int) = apply { pending[k] = v }
            override fun putLong(k: String, v: Long) = apply { pending[k] = v }
            override fun putFloat(k: String, v: Float) = apply { pending[k] = v }
            override fun putBoolean(k: String, v: Boolean) = apply { pending[k] = v }
            override fun remove(k: String) = apply { pending[k] = null }
            override fun clear() = apply { pending.clear(); values.clear() }
            override fun commit(): Boolean {
                val changed = pending.keys.toList()
                for ((k, v) in pending) {
                    if (v == null) values.remove(k) else values[k] = v
                }
                // 真机 apply/commit 会触发已注册的监听；内存版同步触发，
                // 以覆盖 bindStatsGate 的监听刷新路径。
                for (key in changed) {
                    for (listener in listeners) listener.onSharedPreferenceChanged(this@FakePrefs, key)
                }
                return true
            }
            override fun apply() {
                commit()
            }
        }
    }

    private class FakeContext(private val prefs: SharedPreferences) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = prefs
    }

    private fun wallMs(year: Int, month: Int, day: Int, hour: Int = 12): Long {
        val cal = Calendar.getInstance()
        cal.set(year, month - 1, day, hour, 0, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    @Before
    fun setUp() {
        InputStats.resetForTest()
        InputStats.wallMs = { wallMs(2026, 12, 7) }
        InputStats.clockMs = { 1000L }
    }

    @After
    fun tearDown() {
        InputStats.resetForTest()
    }

    @Test
    fun statsSwitch_defaultIsOn() {
        // 新用户（偏好里无此键）：读值默认开，记录正常进行。
        val prefs = FakePrefs()
        val context = FakeContext(prefs)
        assertTrue(InputStats.isStatsEnabled(context))
        assertFalse(prefs.contains(InputStats.KEY_STATS_ENABLED))
        InputStats.noteKeyPress(KeyboardAction.SpaceAction)
        InputStats.noteCommit("你好")
        val stats = InputStats.snapshot(InputStats.Period.DAY)
        assertEquals(1L, stats.total.keypresses)
        assertEquals(1L, stats.total.commits)
    }

    @Test
    fun toggleOff_writesFalseAndStopsRecording() {
        // 开关走的正是 UI 调用的 Context 版写入：偏好落 false、缓存翻 false、
        // 此后按键与提交都不再记录。
        val prefs = FakePrefs()
        val context = FakeContext(prefs)
        InputStats.setStatsEnabled(context, false)
        assertEquals(false, prefs.getBoolean(InputStats.KEY_STATS_ENABLED, true))
        assertFalse(InputStats.statsEnabled)
        InputStats.noteKeyPress(KeyboardAction.SpaceAction)
        InputStats.noteCommit("你好")
        val stats = InputStats.snapshot(InputStats.Period.DAY)
        assertEquals(0L, stats.total.keypresses)
        assertEquals(0L, stats.total.commits)
        assertEquals(0L, stats.total.chars)
    }

    @Test
    fun toggleOnAfterOff_resumesRecording() {
        val prefs = FakePrefs()
        val context = FakeContext(prefs)
        InputStats.setStatsEnabled(context, false)
        InputStats.noteKeyPress(KeyboardAction.SpaceAction)
        assertEquals(0L, InputStats.snapshot(InputStats.Period.DAY).total.keypresses)
        InputStats.setStatsEnabled(context, true)
        assertEquals(true, prefs.getBoolean(InputStats.KEY_STATS_ENABLED, false))
        assertTrue(InputStats.statsEnabled)
        InputStats.noteKeyPress(KeyboardAction.SpaceAction)
        InputStats.noteCommit("你好")
        val stats = InputStats.snapshot(InputStats.Period.DAY)
        assertEquals(1L, stats.total.keypresses)
        assertEquals(1L, stats.total.commits)
    }

    @Test
    fun toggleOff_keepsExistingDataVisible() {
        // 关开关只停新采集（InputStats.kt 文件头口径）：已有数据仍可看。
        val prefs = FakePrefs()
        val context = FakeContext(prefs)
        InputStats.noteCommit("你好世界")
        InputStats.setStatsEnabled(context, false)
        val stats = InputStats.snapshot(InputStats.Period.DAY)
        assertEquals(1L, stats.total.commits)
        assertEquals(4L, stats.total.chars)
    }

    @Test
    fun passwordField_blocksKeyHeatCommitAndCandidateStats() {
        // 安全审计 F-6b6a1305f8／F-3e2ee319e7：密码框内按键热力
        // （字母多重集）与提交计数（密码长度）一律不记；离开密码框
        // （下一字段 start 覆盖门值）后恢复记录。
        InputStats.setPasswordFieldActive(true)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("q"), "Qwerty")
        InputStats.noteKeyPress(KeyboardAction.BackspaceAction, "Qwerty")
        InputStats.noteCommit("hunter2")
        InputStats.noteCandidateSelect(true)
        InputStats.noteCandidatePageFlip()
        val during = InputStats.snapshot(InputStats.Period.DAY)
        assertEquals(0L, during.total.keypresses)
        assertEquals(0L, during.total.commits)
        assertEquals(0L, during.total.chars)
        assertEquals(0L, during.total.candidateSelects)
        assertTrue(during.heat.isEmpty())

        InputStats.setPasswordFieldActive(false)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("q"), "Qwerty")
        InputStats.noteCommit("你好")
        val after = InputStats.snapshot(InputStats.Period.DAY)
        assertEquals(1L, after.total.keypresses)
        assertEquals(1L, after.total.commits)
        assertEquals(1L, after.heat["q"])
    }

    @Test
    fun bindStatsGate_externalEditFlipsCacheThroughListener() {
        // 绑定后，任何一方改偏好（开关写、备份恢复写）都经监听刷新缓存。
        val prefs = FakePrefs()
        val context = FakeContext(prefs)
        InputStats.bindStatsGate(context)
        assertTrue(InputStats.statsEnabled)
        prefs.edit().putBoolean(InputStats.KEY_STATS_ENABLED, false).apply()
        assertFalse(InputStats.statsEnabled)
        prefs.edit().putBoolean(InputStats.KEY_STATS_ENABLED, true).apply()
        assertTrue(InputStats.statsEnabled)
    }

    @Test
    fun setStatsEnabled_prefsOverload_writesSameKey() {
        // SharedPreferences 版是同一写入的 JVM 可测入口径：UI 用的
        // Context 版只是转调它，两者写同一键。
        val prefs = FakePrefs()
        InputStats.setStatsEnabled(prefs, false)
        assertEquals(false, prefs.getBoolean(InputStats.KEY_STATS_ENABLED, true))
        assertFalse(InputStats.statsEnabled)
        InputStats.setStatsEnabled(prefs, true)
        assertEquals(true, prefs.getBoolean(InputStats.KEY_STATS_ENABLED, false))
        assertTrue(InputStats.statsEnabled)
    }
}
