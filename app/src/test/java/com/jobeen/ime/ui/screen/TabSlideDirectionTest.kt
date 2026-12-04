// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import org.junit.Assert.assertEquals
import org.junit.Test

/** tab 滑动方向：目标在后 +1（向左滑入），在前 -1，同 tab 0。 */
class TabSlideDirectionTest {

    @Test
    fun forward_isPlusOne() {
        assertEquals(1, tabSlideDirection(MainTab.HOME, MainTab.FILES))
        assertEquals(1, tabSlideDirection(MainTab.FILES, MainTab.ABOUT))
    }

    @Test
    fun backward_isMinusOne() {
        assertEquals(-1, tabSlideDirection(MainTab.ABOUT, MainTab.HOME))
        assertEquals(-1, tabSlideDirection(MainTab.TOOLS, MainTab.FILES))
    }

    @Test
    fun sameTab_isZero() {
        assertEquals(0, tabSlideDirection(MainTab.HOME, MainTab.HOME))
    }
}
