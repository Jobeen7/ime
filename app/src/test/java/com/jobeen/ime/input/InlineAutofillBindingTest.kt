// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.input

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 内联自动填充字段绑定（安全审计 F-561d4b9705）：膨胀异步完成时
 * 代次已被推进（新响应／换框／结束输入）或字段身份已变，凭据胶囊
 * 一律不上屏；请求时无字段身份 fail-closed。
 */
class InlineAutofillBindingTest {

    private val fieldA = InputFieldKey("com.example.a", 1, 0x81, 0)
    private val fieldB = InputFieldKey("com.example.b", 1, 0x81, 0)
    private val fieldAOtherId = InputFieldKey("com.example.a", 2, 0x81, 0)

    @Test
    fun sameGenerationSameField_shows() {
        assertTrue(inlineAutofillCompletionValid(3, 3, fieldA, fieldA))
    }

    @Test
    fun generationAdvanced_discards() {
        // onStartInput／onFinishInput／新响应推进代次后，旧膨胀结果丢弃。
        assertFalse(inlineAutofillCompletionValid(3, 4, fieldA, fieldA))
    }

    @Test
    fun fieldChanged_discards() {
        assertFalse(inlineAutofillCompletionValid(3, 3, fieldA, fieldB))
        assertFalse(inlineAutofillCompletionValid(3, 3, fieldA, fieldAOtherId))
        assertFalse(inlineAutofillCompletionValid(3, 3, fieldA, null))
    }

    @Test
    fun unknownRequestedField_discards() {
        assertFalse(inlineAutofillCompletionValid(3, 3, null, fieldA))
        assertFalse(inlineAutofillCompletionValid(3, 3, null, null))
    }
}
