// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 全 app 箭头圆润化（2026-12-10 施工单 17 追加，他令“按钮都需要改”）：
 * 返回“<”、设置行“>”、上下移动箭头一律自绘单条折线（圆端＋圆角），
 * 不用 Material 尖角箭头字形。几何是纯函数，见 PrismComponents。
 */
class PrismArrowsTest {

    @Test
    fun chevronPoints_rightAndLeftAreMirrored() {
        val right = chevronPoints(ChevronDirection.Right, dx = 4f, dy = 6f)
        val left = chevronPoints(ChevronDirection.Left, dx = 4f, dy = 6f)
        assertEquals(
            listOf(Offset(-4f, -6f), Offset(4f, 0f), Offset(-4f, 6f)),
            right,
        )
        assertEquals(
            listOf(Offset(4f, -6f), Offset(-4f, 0f), Offset(4f, 6f)),
            left,
        )
    }

    @Test
    fun chevronPoints_topBarGeometryMatchesBackButton() {
        // 顶栏返回钮几何不变（dx 4.5、dy 6.5）：只把两笔直线改成一条
        // 圆角折线，点位一字不动。
        assertEquals(
            listOf(Offset(4.5f, -6.5f), Offset(-4.5f, 0f), Offset(4.5f, 6.5f)),
            chevronPoints(ChevronDirection.Left, dx = 4.5f, dy = 6.5f),
        )
    }

    @Test
    fun strokeArrowSegments_upIsSymmetricAndApexCentered() {
        val segments = strokeArrowSegments(ArrowDirection.Up)
        // 两段：杆＋左头／右头共用顶点（0,-7）；左右头关于 y 轴对称。
        assertEquals(
            listOf(
                listOf(Offset(0f, 7f), Offset(0f, -7f), Offset(-5f, -2f)),
                listOf(Offset(0f, -7f), Offset(5f, -2f)),
            ),
            segments,
        )
    }

    @Test
    fun strokeArrowSegments_downIsMirroredUp() {
        val up = strokeArrowSegments(ArrowDirection.Up)
        val down = strokeArrowSegments(ArrowDirection.Down)
        assertEquals(
            up.map { segment -> segment.map { Offset(it.x, -it.y) } },
            down,
        )
    }
}
