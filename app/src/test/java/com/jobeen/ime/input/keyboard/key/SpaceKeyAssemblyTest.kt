// SPDX-License-Identifier: GPL-3.0-only

package com.jobeen.ime.input.keyboard.key

import org.junit.Assert.assertTrue
import org.junit.Test

/** 工厂空格装配守卫：点按/长按语音/横滑移光标三行为必须齐全。 */
class SpaceKeyAssemblyTest {
    @Test
    fun spaceKeyHasAllThreeBehaviors() {
        val behaviors = spaceKey().behaviors
        assertTrue(behaviors.any { it is KeyDef.Behavior.Press && it.action is KeyboardAction.SpaceAction })
        assertTrue(behaviors.any { it is KeyDef.Behavior.LongPress && it.action is KeyboardAction.VoiceInputAction })
        assertTrue(behaviors.any { it is KeyDef.Behavior.SwipeMoveCursor })
    }
}
