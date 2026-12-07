// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.manager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 短信验证码双层过期（上游 1.16.8 口径移植）：提示 3 分钟、剪贴板码 10 分钟。 */
class SmsCodeSuggestionTest {

    @Test
    fun pillOnlyShowsShortlyAfterArrivalWhileClipboardKeepsCodeLonger() {
        val arrived = 1_000_000L
        assertTrue(ClipboardManager.smsCodeSuggested(arrived, arrived))
        assertTrue(
            ClipboardManager.smsCodeSuggested(
                arrived, arrived + ClipboardManager.SMS_CODE_SUGGESTION_MS - 1,
            ),
        )
        assertFalse(
            ClipboardManager.smsCodeSuggested(
                arrived, arrived + ClipboardManager.SMS_CODE_SUGGESTION_MS,
            ),
        )
        assertFalse(ClipboardManager.smsCodeSuggested(arrived, arrived + 5 * 60_000L))
        assertTrue(ClipboardManager.SMS_CODE_SUGGESTION_MS < ClipboardManager.SMS_CODE_LIFETIME_MS)
    }

    @Test
    fun codeExpiresTenMinutesAfterArrival() {
        val arrived = 1_000_000L
        assertEquals(
            arrived + ClipboardManager.SMS_CODE_LIFETIME_MS,
            ClipboardManager.smsCodeExpiresAt(arrived),
        )
        assertEquals(10 * 60_000L, ClipboardManager.SMS_CODE_LIFETIME_MS)
        assertEquals(3 * 60_000L, ClipboardManager.SMS_CODE_SUGGESTION_MS)
    }
}
