// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import com.jobeen.ime.base.util.PANEL_COLLAPSE_DURATION_MS
import com.jobeen.ime.base.util.PANEL_EXPAND_DURATION_MS
import com.jobeen.ime.base.util.PANEL_EXPAND_START_SCALE
import com.jobeen.ime.input.panel.component.ConfirmOverlay
import com.jobeen.ime.ui.theme.prism.PrismMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 卡片／面板／FAB 动画修复的守卫测试：钉住新值本身（期望按规格
 * 改，不是迁就实现）。Compose 与 View 的动画宿主无真机手段，
 * 这里断言的是抽出的规格常量与动画规格对象；手感仍须真机验收。
 *
 * - 确认卡片：从 0.98 缩放进场、ease-out、200ms（回弹已删）。
 * - 面板展开／收起：从 0.98 展开 120ms、收起 100ms（短于展开）、
 *   进场显式 ease-out。
 * - FAB 闲置淡出：300ms tween＋ease-out，不用弹簧；淡到 0.4 不变。
 * - FAB 扇出收起：150ms 收缩＋淡出，短于展开。
 * - FAB 星芒：转一圈 360°／600ms 不变，缓动改 ease-out。
 */
class FabPanelAnimationFixTest {

    @Test
    fun confirmCardEntersFromNearFullScale() {
        assertEquals(0.98f, ConfirmOverlay.CARD_ENTER_START_SCALE, 0f)
        assertEquals(200L, ConfirmOverlay.CARD_ENTER_DURATION_MS)
    }

    @Test
    fun panelExpandStartsNearFullScaleAndCollapseIsShorter() {
        assertEquals(0.98f, PANEL_EXPAND_START_SCALE, 0f)
        assertEquals(120L, PANEL_EXPAND_DURATION_MS)
        assertEquals(100L, PANEL_COLLAPSE_DURATION_MS)
        assertTrue(
            "收起须短于展开",
            PANEL_COLLAPSE_DURATION_MS < PANEL_EXPAND_DURATION_MS,
        )
    }

    @Test
    fun fabFadeIsTweenEaseOutToSettledAlpha() {
        assertEquals(0.4f, FAB_FADED_ALPHA, 0f)
        assertEquals(300, FAB_FADE_DURATION_MS)
        assertEquals(300, FabFadeSpec.durationMillis)
        assertSame(PrismMotion.EaseOutCubic, FabFadeSpec.easing)
        // ease-out：前 1/4 时间进度已过半，起步不拖沓。
        assertTrue(FabFadeSpec.easing.transform(0.25f) > 0.25f)
    }

    @Test
    fun fabFanoutExitIsShortTweenEaseOut() {
        assertEquals(150, FAB_FANOUT_EXIT_DURATION_MS)
        assertEquals(150, FabFanoutExitSizeSpec.durationMillis)
        assertEquals(150, FabFanoutExitAlphaSpec.durationMillis)
        assertSame(PrismMotion.EaseOutCubic, FabFanoutExitSizeSpec.easing)
        assertSame(PrismMotion.EaseOutCubic, FabFanoutExitAlphaSpec.easing)
    }

    @Test
    fun fabFanoutEnterIsPinnedTweenEaseOut() {
        assertEquals(300, FAB_FANOUT_ENTER_DURATION_MS)
        assertEquals(300, FabFanoutEnterSizeSpec.durationMillis)
        assertEquals(300, FabFanoutEnterAlphaSpec.durationMillis)
        assertSame(PrismMotion.EaseOutCubic, FabFanoutEnterSizeSpec.easing)
        assertTrue(FAB_FANOUT_EXIT_DURATION_MS < FAB_FANOUT_ENTER_DURATION_MS)
    }

    @Test
    fun fabSpinKeepsOneTurnIn600msWithEaseOut() {
        assertEquals(360f, FAB_SPIN_STEP_DEGREES, 0f)
        assertEquals(600, FAB_SPIN_DURATION_MS)
        assertEquals(600, FabSpinSpec.durationMillis)
        assertSame(PrismMotion.EaseOutCubic, FabSpinSpec.easing)
        assertTrue(FabSpinSpec.easing.transform(0.25f) > 0.25f)
    }
}
