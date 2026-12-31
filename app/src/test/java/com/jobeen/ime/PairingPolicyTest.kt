// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime

import com.jobeen.ime.engine.data.EngineMessage
import com.jobeen.ime.input.PairingPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 符号成对：开关/组字/密码门、引号前文守卫、全角对、回退随消息。 */
class PairingPolicyTest {

    @Test
    fun pairText_mapsOpeners() {
        assertEquals("()", PairingPolicy.pairText('('))
        assertEquals("[]", PairingPolicy.pairText('['))
        assertEquals("（）", PairingPolicy.pairText('（'))
        assertEquals("《》", PairingPolicy.pairText('《'))
        assertEquals(null, PairingPolicy.pairText('a'))
        assertEquals(null, PairingPolicy.pairText(')'))
    }

    @Test
    fun shouldPair_gates() {
        assertFalse(PairingPolicy.shouldPair("(", false, false, false, ""))
        assertFalse(PairingPolicy.shouldPair("(", true, true, false, ""))
        assertFalse(PairingPolicy.shouldPair("(", true, false, true, ""))
        assertFalse(PairingPolicy.shouldPair("ab", true, false, false, ""))
        assertFalse(PairingPolicy.shouldPair("x", true, false, false, ""))
        assertTrue(PairingPolicy.shouldPair("(", true, false, false, ""))
        assertTrue(PairingPolicy.shouldPair("【", true, false, false, "hello"))
    }

    @Test
    fun shouldPair_quoteGuard() {
        assertTrue(PairingPolicy.shouldPair("\"", true, false, false, ""))
        assertTrue(PairingPolicy.shouldPair("\"", true, false, false, " "))
        assertTrue(PairingPolicy.shouldPair("\"", true, false, false, "，"))
        assertFalse(PairingPolicy.shouldPair("\"", true, false, false, null))
        assertFalse(PairingPolicy.shouldPair("\"", true, false, false, "a"))
        assertFalse(PairingPolicy.shouldPair("'", true, false, false, "中"))
        assertTrue(PairingPolicy.shouldPair("'", true, false, false, "（"))
    }

    @Test
    fun cursorBackTravelsWithCommitMessage() {
        // 普通提交不带回退，成对提交的回退只属于它自己，
        // 不会被相邻的普通提交偷走。
        assertEquals(0, EngineMessage.Commit("a").cursorBack)
        assertEquals(1, EngineMessage.Commit("()", cursorBack = 1).cursorBack)
    }
}
