// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.manager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 剪贴板多实体提取（上游 v4.0.2 移植）：种类、优先级、各正则与
 * 诱饵排除；验证码分支走 Jime 自身抽取器（上游 口径），不是上游
 * 的先中先得。
 */
class ClipboardSmartExtractorTest {

    @Test
    fun otpSkipsYearDecoy_upstreamTestCase() {
        // 上游 ClipboardManagerTest 同款用例：2026 是年份诱饵，不是码。
        val primary = ClipboardSmartExtractor.extractPrimary("2026年安全提醒：您的登录验证码是 638291，请勿泄露")
        assertEquals(SmartClipKind.OTP_CODE, primary?.kind)
        assertEquals("638291", primary?.extractedValue)
    }

    @Test
    fun pickupHyphenatedShelfCode() {
        val primary = ClipboardSmartExtractor.extractPrimary("菜鸟驿站取件码 3-2-1048")
        assertEquals(SmartClipKind.PICKUP_CODE, primary?.kind)
        assertEquals("3-2-1048", primary?.extractedValue)
    }

    @Test
    fun pickupCabinetCode() {
        val primary = ClipboardSmartExtractor.extractPrimary("丰巢取件码 425666")
        assertEquals(SmartClipKind.PICKUP_CODE, primary?.kind)
        assertEquals("425666", primary?.extractedValue)
    }

    @Test
    fun pickupBeatsOtpInPriority() {
        // 验证码离自己的关键词更近（1 字），取件码离自己的关键词 2 字：
        // 抽取器取 638291，取件码仍是首要实体。
        val all = ClipboardSmartExtractor.extractAll("验证码 638291，菜鸟驿站的取件码是 3-2-1048")
        assertEquals(SmartClipKind.PICKUP_CODE, all.firstOrNull()?.kind)
        assertEquals("3-2-1048", all.firstOrNull()?.extractedValue)
        assertTrue(all.any { it.kind == SmartClipKind.OTP_CODE && it.extractedValue == "638291" })
    }

    @Test
    fun otpTieBetweenPickupAndCodeShowsNoOtp() {
        // 两码离各自关键词都是 1 字，打平 → 抽取器不猜（上游 口径），
        // 列表里只有取件码，首要实体仍是取件码。
        val all = ClipboardSmartExtractor.extractAll("取件码是 3-2-1048，验证码 638291")
        assertEquals(SmartClipKind.PICKUP_CODE, all.firstOrNull()?.kind)
        assertEquals("3-2-1048", all.firstOrNull()?.extractedValue)
        assertTrue(all.none { it.kind == SmartClipKind.OTP_CODE })
    }

    @Test
    fun pickupRestatementNotDuplicatedAsOtp() {
        // 抽取器把 "取件码 3-2-1048" 拼成 321048 当验证码候选（离取件码
        // 最近），它与已认领的取件码是同一串数字，不再出 OTP 实体。
        val all = ClipboardSmartExtractor.extractAll("菜鸟驿站取件码 3-2-1048，您的登录验证码是 638291")
        assertEquals(SmartClipKind.PICKUP_CODE, all.firstOrNull()?.kind)
        assertEquals("3-2-1048", all.firstOrNull()?.extractedValue)
        assertTrue(all.none { it.kind == SmartClipKind.OTP_CODE })
    }

    @Test
    fun otpTieShowsNothing() {
        // 两码打平不猜（上游 口径，走 Jime 自身抽取器）。
        assertEquals(
            emptyList<SmartClipExtraction>(),
            ClipboardSmartExtractor.extractAll("验证码:1234，确认码:5678"),
        )
    }

    @Test
    fun trackingNumberExplicitCarrier() {
        val primary = ClipboardSmartExtractor.extractPrimary("您的顺丰快递单号 SF1234567890123，请查收")
        assertEquals(SmartClipKind.TRACKING_NUMBER, primary?.kind)
        assertEquals("SF1234567890123", primary?.extractedValue)
    }

    @Test
    fun mobileIsNotTrackingNumber() {
        // 11 位手机号在单号上下文里也不算单号（上游同款守卫）。
        val all = ClipboardSmartExtractor.extractAll("快递单号 13800138000")
        assertTrue(all.none { it.kind == SmartClipKind.TRACKING_NUMBER })
        assertEquals("13800138000", all.firstOrNull { it.kind == SmartClipKind.PHONE }?.extractedValue)
    }

    @Test
    fun urlTrimsTrailingPunctuation() {
        val primary = ClipboardSmartExtractor.extractPrimary("详情见 https://example.com/order/123。")
        assertEquals(SmartClipKind.URL, primary?.kind)
        assertEquals("https://example.com/order/123", primary?.extractedValue)
        assertEquals("example.com", primary?.chipLabel)
    }

    @Test
    fun emailExtracted() {
        val primary = ClipboardSmartExtractor.extractPrimary("请发到 test@example.com 谢谢")
        assertEquals(SmartClipKind.EMAIL, primary?.kind)
        assertEquals("test@example.com", primary?.extractedValue)
    }

    @Test
    fun phoneExtractedDigitsOnly() {
        val primary = ClipboardSmartExtractor.extractPrimary("我的电话是 13800138000")
        assertEquals(SmartClipKind.PHONE, primary?.kind)
        assertEquals("13800138000", primary?.extractedValue)
    }

    @Test
    fun addressNeedsHintAndPhonePresent() {
        val all = ClipboardSmartExtractor.extractAll("收货地址：北京市朝阳区建国路88号，联系电话 13800138000")
        assertTrue(all.any { it.kind == SmartClipKind.ADDRESS })
        assertTrue(all.any { it.kind == SmartClipKind.PHONE })
        // 优先级：电话在地址之前，首要实体是电话。
        assertEquals(SmartClipKind.PHONE, all.firstOrNull()?.kind)
    }

    @Test
    fun sameValueExtractedOnce() {
        val all = ClipboardSmartExtractor.extractAll("电话 13800138000，备用 13800138000")
        assertEquals(1, all.count { it.kind == SmartClipKind.PHONE })
    }

    @Test
    fun noEntityForPlainText() {
        assertEquals(emptyList<SmartClipExtraction>(), ClipboardSmartExtractor.extractAll("今天天气不错，适合出门"))
        assertNull(ClipboardSmartExtractor.extractPrimary("今天天气不错，适合出门"))
        assertEquals(emptyList<SmartClipExtraction>(), ClipboardSmartExtractor.extractAll("   "))
    }
}
