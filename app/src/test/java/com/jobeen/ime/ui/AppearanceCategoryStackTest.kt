// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import com.jobeen.ime.ui.screen.AppearanceCategory
import com.jobeen.ime.ui.screen.AppearanceCategoryStack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 外观页分组返回栈（2026-12-08 用户实拍：主页点键盘字体进字体页，返回应
 * 直接回主页，不经过外观分类列表）。钉死：直达进入时返回直接出页；从分类
 * 列表进入时返回先回列表；应用外观内点字体进字体分组后返回先回应用外观。
 * 栈是纯数据，导航本身无 Compose UI 测试，行为由本单测＋代码核对覆盖。
 */
class AppearanceCategoryStackTest {

    /** 主页键盘字体直达进入：当前即 FONTS，返回直接出页。 */
    @Test
    fun directFonts_backExits() {
        val stack = AppearanceCategoryStack.initial(AppearanceCategory.FONTS)
        assertEquals(AppearanceCategory.FONTS, stack.current)
        val (next, stay) = stack.back()
        assertFalse(stay)
        assertEquals(stack, next)
    }

    /** 关于外观与主题直达进入：当前即 APP，返回直接出页。 */
    @Test
    fun directApp_backExits() {
        val stack = AppearanceCategoryStack.initial(AppearanceCategory.APP)
        assertEquals(AppearanceCategory.APP, stack.current)
        val (_, stay) = stack.back()
        assertFalse(stay)
    }

    /** 调色板动作进入分类列表：当前为空，返回出页。 */
    @Test
    fun hub_backExits() {
        val stack = AppearanceCategoryStack.initial(null)
        assertEquals(null, stack.current)
        val (_, stay) = stack.back()
        assertFalse(stay)
    }

    /** 分类列表点字体：返回先回列表，再返回才出页。 */
    @Test
    fun hubPushFonts_backGoesToHubThenExits() {
        var stack = AppearanceCategoryStack.initial(null)
        stack = stack.push(AppearanceCategory.FONTS)
        assertEquals(AppearanceCategory.FONTS, stack.current)
        val (afterFirst, stayFirst) = stack.back()
        assertTrue(stayFirst)
        assertEquals(null, afterFirst.current)
        val (_, staySecond) = afterFirst.back()
        assertFalse(staySecond)
    }

    /** 分类列表点应用外观：返回先回列表。 */
    @Test
    fun hubPushApp_backGoesToHub() {
        var stack = AppearanceCategoryStack.initial(null)
        stack = stack.push(AppearanceCategory.APP)
        assertEquals(AppearanceCategory.APP, stack.current)
        val (after, stay) = stack.back()
        assertTrue(stay)
        assertEquals(null, after.current)
    }

    /** 应用外观内点字体：返回先回应用外观，再返回才出页。 */
    @Test
    fun directAppPushFonts_backGoesToAppThenExits() {
        var stack = AppearanceCategoryStack.initial(AppearanceCategory.APP)
        stack = stack.push(AppearanceCategory.FONTS)
        assertEquals(AppearanceCategory.FONTS, stack.current)
        val (afterFirst, stayFirst) = stack.back()
        assertTrue(stayFirst)
        assertEquals(AppearanceCategory.APP, afterFirst.current)
        val (_, staySecond) = afterFirst.back()
        assertFalse(staySecond)
    }
}
