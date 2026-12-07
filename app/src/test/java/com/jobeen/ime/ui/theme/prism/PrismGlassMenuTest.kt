// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M8：PrismGlassMenu（185 行，5 页在用）零测试。本文件钉死其中
 * JVM 可测的纯逻辑——菜单项的数据契约（[PrismGlassMenuItem]）：
 * 默认启用、非破坏性；禁用项与破坏性项的构造；点击回调本身。
 * 调用方实证：SchemaSettingsScreen 把进行中的操作（切换／部署／
 * 导入／下载）以 enabled=false 传进来；BuiltinThemeScreen 把
 * 「重置内置主题」以 danger=true 传进来。
 *
 * 覆盖缺口（无纯函数接缝，JVM 测不了，需 Compose UI 测试）：
 * - 菜单落点数学（estHeight＝项数×46dp＋12dp、锚点翻向 yPos、
 *   safeTop／safeBottom 夹取、anchorShiftX）全内联在 PrismGlassMenu
 *   的组合代码里；min 112dp／max 280dp 宽界也在同一处。
 *   想测它们须先抽一个纯函数（如 prismMenuLayout(…)）。
 * - enabled=false 时点击无效、danger 项显错误色，都是组合层的
 *   clickable／颜色分支，不在数据层。
 */
class PrismGlassMenuTest {

    @Test
    fun menuItem_defaults_areEnabledAndNotDangerous() {
        var clicked = false
        val item = PrismGlassMenuItem(label = "导出应用设置") { clicked = true }
        assertEquals("导出应用设置", item.label)
        assertTrue(item.enabled)
        assertFalse(item.danger)
        item.onClick()
        assertTrue(clicked)
    }

    @Test
    fun menuItem_disabledItem_keepsLabelAndCallback() {
        // 禁用只禁点击（组合层 clickable(enabled=…) 负责），
        // 数据层仍保留标签与回调：恢复启用后不用重建菜单项。
        var clicked = false
        val item = PrismGlassMenuItem(
            label = "下载方案",
            enabled = false,
        ) { clicked = true }
        assertEquals("下载方案", item.label)
        assertFalse(item.enabled)
        assertFalse(item.danger)
        // 回调本身仍可调用（测的是数据契约，不是 UI 的点击门禁）。
        item.onClick()
        assertTrue(clicked)
    }

    @Test
    fun menuItem_dangerItem_isMarkedDestructive() {
        val item = PrismGlassMenuItem(
            label = "重置内置主题",
            danger = true,
        ) { }
        assertTrue(item.danger)
        assertTrue(item.enabled)
    }

    @Test
    fun menuItem_copy_preservesContract() {
        // 忙时禁用／闲时恢复的常用写法：copy(enabled=…) 只改启用位。
        val item = PrismGlassMenuItem(label = "导入方案") { }
        val busy = item.copy(enabled = false)
        assertEquals("导入方案", busy.label)
        assertFalse(busy.enabled)
        assertFalse(busy.danger)
        assertEquals(item, item.copy(enabled = true))
        assertNotEquals(item, busy)
    }

    @Test
    fun menuItem_checkedPrefix_isPartOfLabel() {
        // 调用方用 "✓ " 前缀表示当前选中项（BuiltinThemeScreen 颜色模式
        // 菜单）：前缀就是标签文本本身，不另设字段。
        val item = PrismGlassMenuItem(label = "✓ 跟随系统") { }
        assertTrue(item.label.startsWith("✓ "))
        assertEquals("跟随系统", item.label.removePrefix("✓ "))
    }
}
