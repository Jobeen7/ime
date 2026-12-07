// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import com.jobeen.ime.ui.screen.PointerInputChangeFixtures
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M4：点按修复的复现测试在玻璃合入中随旧底栏一起丢了
 * （DockTabReleaseTest.kt，含机制钉死测试
 * consumeBeforeCheck_alwaysReportsCanceled；旧底栏的
 * dockTapReleaseCanceled 也已删除，故原文件无法原样恢复）。
 * 现网底栏是 Prism 实现：页签点按走标准 Modifier.clickable
 * （LiquidPrismDock.kt:599 的 DockTabs onClick → onSelect），
 * 拖动松手走 PrismDockGlass.kt:106,121 的
 * changedToUpIgnoreConsumed()。本文件是等价回归测试，钉死
 * Prism 路径免疫旧 bug 类（consume 先后顺序）：
 * 即使松手 change 已被他人消费，Prism 的松手判据仍认作抬手，
 * 点按提交、拖动落点都不被误判为取消。
 *
 * 覆盖缺口（JVM-only 套件测不了，需 Compose UI 测试）：
 * clickable 点按真的触发 onSelect、拖动超过 tapSlop 才切页，
 * 这两段逻辑在 LiquidPrismDock.kt 的组合代码里是内联的，无纯函数
 * 接缝；此处只钉死它依赖的松手判据语义。
 */
class PrismDockTapTest {

    /** Prism 松手判据：已被消费的抬手仍认作抬手（免疫 consume 先后顺序）。 */
    @Test
    fun consumedTapUp_isStillUpIgnoreConsumed() {
        val upChange = PointerInputChangeFixtures.tapUp(
            PointerInputChangeFixtures.tapDown(600f, 50f),
        )
        upChange.consume()
        assertTrue(upChange.changedToUpIgnoreConsumed())
    }

    /**
     * 机制钉死（旧 bug 根因对照）：同一已被消费的抬手，
     * changedToUp() 返回 false——旧底栏先 consume 再用它判断，
     * 每一次松手都被当成取消，透镜一次没动、页面一次没切
     * （复现视频 eba9279f…）。Prism 路径不用它。
     */
    @Test
    fun consumedTapUp_isNotUpWithChangedToUp() {
        val upChange = PointerInputChangeFixtures.tapUp(
            PointerInputChangeFixtures.tapDown(600f, 50f),
        )
        upChange.consume()
        assertFalse(upChange.changedToUp())
    }

    /** 正常点按松手：两种判据都认作抬手。 */
    @Test
    fun unconsumedTapUp_isUpByBothChecks() {
        val upChange = PointerInputChangeFixtures.tapUp(
            PointerInputChangeFixtures.tapDown(600f, 50f),
        )
        assertTrue(upChange.changedToUp())
        assertTrue(upChange.changedToUpIgnoreConsumed())
    }

    /** 按下本身不是抬手：两种判据都为假（防判据在按下时误触发）。 */
    @Test
    fun tapDown_isNotUpByEitherCheck() {
        val downChange = PointerInputChangeFixtures.tapDown(600f, 50f)
        assertFalse(downChange.changedToUp())
        assertFalse(downChange.changedToUpIgnoreConsumed())
    }
}
