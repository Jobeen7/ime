// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.ui.input.pointer.changedToUp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 底栏松手判据：点按/拖动松手后是否取消，决定透镜是落到新 tab 并 onSelect，
 * 还是弹回原 tab、不切换。
 * 复现视频 eba9279f…：点 文件/关于/工具，透镜一次没动、页面一次没切。
 */
class DockTabReleaseTest {

    /** 正常点按松手：down(600,50) → up，不取消。 */
    @Test
    fun normalTapRelease_isNotCanceled() {
        val upChange = PointerInputChangeFixtures.tapUp(
            PointerInputChangeFixtures.tapDown(600f, 50f),
        )
        assertFalse(dockTapReleaseCanceled(upChange))
    }

    /** 他人已消费的松手：别的 handler 先 consume 过，判取消（透镜弹回）。 */
    @Test
    fun consumedUpRelease_isCanceled() {
        val upChange = PointerInputChangeFixtures.tapUp(
            PointerInputChangeFixtures.tapDown(600f, 50f),
        )
        upChange.consume()
        assertTrue(dockTapReleaseCanceled(upChange))
    }

    /**
     * 机制钉死：Compose 1.11.4 的 changedToUp() 对已消费的 change 返回 false
     * （PointerEventKt.changedToUp 先查 isConsumed）。所以先 consume 再判断，
     * 每一次松手都被当成取消——这就是 eba9279f… 的根因。
     */
    @Test
    fun consumeBeforeCheck_alwaysReportsCanceled() {
        val upChange = PointerInputChangeFixtures.tapUp(
            PointerInputChangeFixtures.tapDown(600f, 50f),
        )
        upChange.consume()
        assertFalse(upChange.changedToUp())
    }

    /** 未消费的正常松手，changedToUp() 为真。 */
    @Test
    fun unconsumedUpRelease_changedToUpIsTrue() {
        val upChange = PointerInputChangeFixtures.tapUp(
            PointerInputChangeFixtures.tapDown(600f, 50f),
        )
        assertTrue(upChange.changedToUp())
    }
}
