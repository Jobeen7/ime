// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.manager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 验证码抽取＋提示条状态（重点候选 8-5）：锚定优先、日期／手机号不误抽。 */
class VerificationCodeExtractorTest {

    @Test
    fun keywordAnchored() {
        assertEquals("123456", VerificationCodeExtractor.extract("您的验证码是123456，请勿泄露"))
        assertEquals("123456", VerificationCodeExtractor.extract("验证码： 123 456"))
        assertEquals("1234", VerificationCodeExtractor.extract("验证码1234，订单5678"))
        assertEquals("987654", VerificationCodeExtractor.extract("Your verification code is 987654."))
        assertEquals("112233", VerificationCodeExtractor.extract("动态码为 112233"))
    }

    @Test
    fun standalone() {
        // WO52 5.2：无锚点（无关键词／网址）的独立数字串不再抽取——
        // 取数口径改为“先找关键词命中，再在附近取 4–6 位数字”。
        assertNull(VerificationCodeExtractor.extract("复制这个 123456 粘贴"))
        assertEquals("1234", VerificationCodeExtractor.extract("取件码 1234"))
        assertNull(VerificationCodeExtractor.extract("会议 2026-10-29 下午三点"))
        assertNull(VerificationCodeExtractor.extract("电话 13812345678 请联系"))
        assertNull(VerificationCodeExtractor.extract("版本 1.2345 已发布"))
        assertNull(VerificationCodeExtractor.extract("只有 123 三位数"))
        assertNull(VerificationCodeExtractor.extract("九位 123456789 太长"))
        assertNull(VerificationCodeExtractor.extract(""))
    }

    /** WO52 5.2：简繁关键词全表＋拉丁关键词（verification/passcode/code/otp/pin）。 */
    @Test
    fun keywordVariantsTraditionalAndLatin() {
        assertEquals("654321", VerificationCodeExtractor.extract("您的驗證碼是654321"))
        assertEquals("654321", VerificationCodeExtractor.extract("确认码：654321"))
        assertEquals("654321", VerificationCodeExtractor.extract("激活码 654321"))
        assertEquals("654321", VerificationCodeExtractor.extract("安全码 654321"))
        assertEquals("654321", VerificationCodeExtractor.extract("识别码 654321"))
        assertEquals("654321", VerificationCodeExtractor.extract("动态密码是654321"))
        assertEquals("654321", VerificationCodeExtractor.extract("验证密码 654321"))
        assertEquals("654321", VerificationCodeExtractor.extract("一次性密码 654321"))
        assertEquals("654321", VerificationCodeExtractor.extract("短信码 654321"))
        assertEquals("654321", VerificationCodeExtractor.extract("提货码 654321"))
        assertEquals("654321", VerificationCodeExtractor.extract("Your passcode is 654321"))
        assertEquals("654321", VerificationCodeExtractor.extract("Your OTP is 654321"))
        assertEquals("654321", VerificationCodeExtractor.extract("Your PIN is 654321"))
        assertEquals("654321", VerificationCodeExtractor.extract("verification 654321"))
        // 拉丁 code/otp/pin 须有词边界：barcode 内含 code 不锚定
        assertNull(VerificationCodeExtractor.extract("barcode 654321"))
    }

    /** WO52 5.2：按与网址/关键词的距离取最近者。 */
    @Test
    fun nearestToAnchorWins() {
        assertEquals(
            "123456",
            VerificationCodeExtractor.extract("订单5678，验证码123456"),
        )
        assertEquals(
            "1234",
            VerificationCodeExtractor.extract("验证码1234，订单5678"),
        )
        assertEquals(
            "123456",
            VerificationCodeExtractor.extract("详见 https://example.com/ 验证码 123456，订单 5678"),
        )
    }

    /** WO52 5.2：URL 排除——网址内的数字不是验证码。 */
    @Test
    fun urlNumbersExcluded() {
        assertNull(VerificationCodeExtractor.extract("点 https://example.com/123456 验证"))
        assertEquals(
            "123456",
            VerificationCodeExtractor.extract("验证码 123456 https://example.com/654321"),
        )
    }

    /** B-V-1：网址不再是锚点；紧贴网址的数字不取；2026 年无关键词不取。 */
    @Test
    fun urlNoLongerAnchors() {
        // 只有网址、无关键词：数字不再命中（"2026年"不提取）
        assertNull(VerificationCodeExtractor.extract("点 https://example.com/ 123456 验证"))
        assertNull(VerificationCodeExtractor.extract("2026年 https://example.com/"))
        // 紧贴网址的数字不取（即使有关键词在别处）：数字落在网址内
        assertNull(VerificationCodeExtractor.extract("验证码 https://example.com/123456"))
        assertNull(VerificationCodeExtractor.extract("验证码 https://example.com/x123456"))
        // 与网址隔一个空格即不算紧贴，照常命中
        assertEquals(
            "123456",
            VerificationCodeExtractor.extract("验证码 123456 https://example.com/x"),
        )
        // 上游 诱饵规则：关键词后的 "2026年" 是年份诱饵（年字），不是验证码
        assertNull(VerificationCodeExtractor.extract("验证码 2026年"))
    }

    /** 上游 口径：数字 4–8 位，7–8 位同样命中（旧 Jime 只认 4–6 位）。 */
    @Test
    fun fourToEightDigits() {
        assertEquals("1234567", VerificationCodeExtractor.extract("验证码 1234567"))
        assertEquals("12345678", VerificationCodeExtractor.extract("验证码 12345678"))
        assertNull(VerificationCodeExtractor.extract("验证码 123"))
        assertEquals("123456", VerificationCodeExtractor.extract("验证码 123456"))
    }

    @Test
    fun keywordBeatsEarlierStandalone() {
        assertEquals(
            "123456",
            VerificationCodeExtractor.extract("订单2026，验证码123456"),
        )
    }

    @Test
    fun promptState_codePreferred() {
        val state = ClipboardPromptState()
        assertNull(state.displayText)
        state.onClipboardText("您的验证码是123456，请勿泄露")
        assertEquals("123456", state.latestCode)
        assertEquals("123456", state.displayText)
        state.onClipboardText("普通文本无数字")
        assertNull(state.latestCode)
        assertEquals("普通文本无数字", state.displayText)
        state.clear()
        assertNull(state.displayText)
    }

    // ── 以下为 上游 1.16.8 规则移植（VerificationCodeExtractorTest 移植） ──

    /** 4–8 位全长＋中/繁/日/英关键词，关键词前后都认。 */
    @Test
    fun cyimeKeywordsAllLengths() {
        for (code in listOf("0123", "012345", "0123456", "01234567")) {
            for (word in listOf("验证码", "确认码", "認証コード", "確認コード", "認証番号", "OTP", "verification code", "ワンタイムパスワード")) {
                assertEquals("$word $code", code, VerificationCodeExtractor.extract("$word: $code"))
                assertEquals("$code $word", code, VerificationCodeExtractor.extract("$code はあなたの $word"))
            }
        }
    }

    /** 全角数字归一化＋前导零保留。 */
    @Test
    fun cyimeFullWidthDigits() {
        assertEquals("012345", VerificationCodeExtractor.extract("確認コードは０１２３４５です。"))
        assertEquals("012345", VerificationCodeExtractor.extract("確認コード（6桁）は012345です。"))
    }

    /** 无关数字不误抽＋必须有关键词锚点＋诱饵排除。 */
    @Test
    fun cyimeIgnoresUnrelatedNumbers() {
        assertNull(VerificationCodeExtractor.extract("订单123456，金额8888，电话13812345678"))
        assertEquals("123456", VerificationCodeExtractor.extract("客服4001234567，验证码123456，5分钟内有效。"))
        assertNull(VerificationCodeExtractor.extract("验证码123456789"))
        assertNull(VerificationCodeExtractor.extract("验证码A123456B"))
        assertNull(VerificationCodeExtractor.extract("验证码。订单123456"))
        assertNull(VerificationCodeExtractor.extract("123456"))
        assertEquals("123456", VerificationCodeExtractor.extract("認証コード\n123456"))
        assertNull(VerificationCodeExtractor.extract("验证码有效期2026年10月1日"))
        assertNull(VerificationCodeExtractor.extract("确认码请咨询电话03-1234-5678"))
    }

    /** 两个候选码同样可信 → 不猜，返回 null（上游 口径）。 */
    @Test
    fun cyimeDoesNotGuessBetweenEquallyPlausibleCodes() {
        assertNull(VerificationCodeExtractor.extract("验证码:1234，确认码:5678"))
    }

    /** isCode 只认 4–8 位纯数字。 */
    @Test
    fun isCodeOnlyFourToEightDigits() {
        assertEquals(true, VerificationCodeExtractor.isCode("1234"))
        assertEquals(true, VerificationCodeExtractor.isCode("12345678"))
        assertEquals(false, VerificationCodeExtractor.isCode("123"))
        assertEquals(false, VerificationCodeExtractor.isCode("123456789"))
        assertEquals(false, VerificationCodeExtractor.isCode("12345a"))
        assertEquals(false, VerificationCodeExtractor.isCode(""))
    }

}
