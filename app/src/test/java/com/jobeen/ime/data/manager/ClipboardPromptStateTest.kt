// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.manager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 剪贴板提示条状态（接线轮 R4）：验证码优先显示、提交后清除、滞后不贴错。 */
class ClipboardPromptStateTest {

    @Test
    fun codePreferredOverFullText() {
        val state = ClipboardPromptState()
        state.onClipboardText("您的验证码是123456，请勿泄露")
        assertEquals("123456", state.displayText)
        assertEquals("123456", state.displayTextFor("您的验证码是123456，请勿泄露"))
    }

    @Test
    fun plainTextShownAsIs() {
        val state = ClipboardPromptState()
        state.onClipboardText("hello world")
        assertEquals("hello world", state.displayText)
        assertEquals("hello world", state.displayTextFor("hello world"))
    }

    @Test
    fun stalePromptNeverOverwritesOtherText() {
        val state = ClipboardPromptState()
        state.onClipboardText("您的验证码是123456，请勿泄露")
        // 提示态跟踪旧文本时，新文本仍显示原文，不贴旧验证码
        assertEquals("另一条消息", state.displayTextFor("另一条消息"))
    }

    @Test
    fun clearHidesPrompt() {
        val state = ClipboardPromptState()
        state.onClipboardText("您的验证码是123456，请勿泄露")
        state.clear()
        assertNull(state.displayText)
        assertEquals(
            "您的验证码是123456，请勿泄露",
            state.displayTextFor("您的验证码是123456，请勿泄露"),
        )
    }

    @Test
    fun smsCodePreferredAndClearedSeparately() {
        val state = ClipboardPromptState()
        state.onSmsCode("123456")
        assertEquals("123456", state.displayText)
        assertEquals("123456", state.displayTextFor("123456"))
        state.clearSmsCode()
        assertNull(state.displayText)
    }

    @Test
    fun smsCodeDoesNotHideNewerClipboardText() {
        val state = ClipboardPromptState()
        state.onSmsCode("123456")
        state.onClipboardText("另一条消息")
        // 新文本到达后，短信码仍在提示期内优先显示
        assertEquals("123456", state.displayText)
        state.clearSmsCode()
        assertEquals("另一条消息", state.displayText)
    }

    /** 双胶囊：实体与全文不同时出实体胶囊。 */
    @Test
    fun entityShownWhenItDiffersFromFullText() {
        val state = ClipboardPromptState()
        val text = "您的顺丰快递单号 SF1234567890123，请查收"
        state.onClipboardText(text)
        val entity = state.entityFor(text)
        assertEquals(SmartClipKind.TRACKING_NUMBER, entity?.kind)
        assertEquals("SF1234567890123", entity?.extractedValue)
        // 无验证码时提示仍是全文（实体只决定胶囊，不改 displayText）。
        assertEquals(text, state.displayText)
    }

    /** 双胶囊：实体即全文时只画单 pill。 */
    @Test
    fun entityHiddenWhenItEqualsFullText() {
        val state = ClipboardPromptState()
        state.onClipboardText("SF1234567890123")
        assertNull(state.entityFor("SF1234567890123"))
    }

    /** 双胶囊：剪贴板验证码是备用（自动提取没改写时才出实体胶囊）。 */
    @Test
    fun otpEntityFromClipboardWhenNotRewritten() {
        val state = ClipboardPromptState()
        val text = "您的验证码是123456，请勿泄露"
        state.onClipboardText(text)
        val entity = state.entityFor(text)
        assertEquals(SmartClipKind.OTP_CODE, entity?.kind)
        assertEquals("123456", entity?.extractedValue)
    }

    /**
     * 三处交界之去重：短信码独占提示条时，剪贴板实体不重复出；
     * 短信码清除后，剪贴板实体接力显示（同一码不同时出两个 pill）。
     */
    @Test
    fun entityHiddenWhileSmsCodeActiveThenRelayed() {
        val state = ClipboardPromptState()
        val text = "您的顺丰快递单号 SF1234567890123，请查收"
        state.onSmsCode("123456")
        state.onClipboardText(text)
        assertNull(state.entityFor(text))
        state.clearSmsCode()
        assertEquals("SF1234567890123", state.entityFor(text)?.extractedValue)
    }

    /** 双胶囊：提示态跟踪的不是本条时不贴实体。 */
    @Test
    fun entityHiddenForStaleText() {
        val state = ClipboardPromptState()
        state.onClipboardText("您的顺丰快递单号 SF1234567890123，请查收")
        assertNull(state.entityFor("另一条消息"))
    }

    /** clear 连实体一起清掉。 */
    @Test
    fun clearDropsEntity() {
        val state = ClipboardPromptState()
        val text = "您的顺丰快递单号 SF1234567890123，请查收"
        state.onClipboardText(text)
        state.clear()
        assertNull(state.primaryEntity)
        assertNull(state.entityFor(text))
    }
}
