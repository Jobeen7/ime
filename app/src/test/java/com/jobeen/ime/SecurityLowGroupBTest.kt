// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime

import com.jobeen.ime.data.backup.BackupManager
import com.jobeen.ime.data.manager.AppReset
import com.jobeen.ime.data.manager.ClipboardManager
import com.jobeen.ime.data.manager.VerificationCodeSmsReceiver
import com.jobeen.ime.input.stats.InputStats
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 安全审计低危 B 组回归（2026-12-14）：
 * F-b193a063a6 备份头上限、F-25bbaafa6d 短信标签伪造、
 * F-5ed0e146c3 短信不覆盖近期剪贴板、F-272c3c9ef9 重置清
 * 数据库与遗漏 prefs。F-c03d9f2911 云语音同意键已在
 * BackupRestoreDirKeysTest 覆盖。
 */
class SecurityLowGroupBTest {

    // ── F-b193a063a6：备份头预检 ──

    @Test
    fun backupHeader_normalHeaderAccepted() {
        val header = """{"format":"jime-backup","version":1,"createdAt":1,""" +
            """"kdf":"PBKDF2WithHmacSHA256","iterations":600000,""" +
            """"salt":"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",""" +
            """"iv":"AAAAAAAAAAAAAAAA"}"""
        assertTrue(BackupManager.isPlausibleBackupHeader(header.toByteArray()))
    }

    @Test
    fun backupHeader_oversizedRejected() {
        val big = ByteArray(BackupManager.MAX_HEADER_BYTES + 1) { 'a'.code.toByte() }
        assertFalse(BackupManager.isPlausibleBackupHeader(big))
        assertFalse(BackupManager.isPlausibleBackupHeader(ByteArray(0)))
    }

    @Test
    fun backupHeader_deepNestingRejected() {
        val deep = ("{\"a\":".repeat(50) + "1" + "}".repeat(50)).toByteArray()
        assertFalse(BackupManager.isPlausibleBackupHeader(deep))
        assertFalse(BackupManager.isPlausibleBackupHeader("{\"a\":1".toByteArray()))
        assertFalse(BackupManager.isPlausibleBackupHeader("}".toByteArray()))
    }

    @Test
    fun saltIv_exactLengthsOnly() {
        assertTrue(BackupManager.isValidSaltIv(ByteArray(32), ByteArray(12)))
        assertFalse(BackupManager.isValidSaltIv(ByteArray(31), ByteArray(12)))
        assertFalse(BackupManager.isValidSaltIv(ByteArray(33), ByteArray(12)))
        assertFalse(BackupManager.isValidSaltIv(ByteArray(32), ByteArray(11)))
        assertFalse(BackupManager.isValidSaltIv(ByteArray(4096), ByteArray(4096)))
        assertFalse(BackupManager.isValidSaltIv(null, ByteArray(12)))
        assertFalse(BackupManager.isValidSaltIv(ByteArray(32), null))
    }

    // ── F-25bbaafa6d：短信码登记认证与开关门 ──

    @Test
    fun pendingSmsCode_onlyRegisteredCodeConsumedOnce() {
        ClipboardManager.markSmsCodeWritten("123456", now = 1_000L)
        // 伪造 clip 的码不一致：不命中、也不顶掉真登记
        assertFalse(ClipboardManager.consumePendingSmsCode("654321", now = 2_000L))
        assertTrue(ClipboardManager.consumePendingSmsCode("123456", now = 2_000L))
        // 消费一次后不再命中
        assertFalse(ClipboardManager.consumePendingSmsCode("123456", now = 3_000L))
    }

    @Test
    fun pendingSmsCode_expiredRegistrationRejected() {
        ClipboardManager.markSmsCodeWritten("123456", now = 1_000L)
        val afterLifetime = 1_000L + ClipboardManager.SMS_CODE_LIFETIME_MS
        assertFalse(ClipboardManager.consumePendingSmsCode("123456", now = afterLifetime))
    }

    @Test
    fun smsPrompt_requiresBothSwitchesAndWindow() {
        val ts = 10_000L
        assertTrue(ClipboardManager.shouldPromptSmsCode(true, true, ts, ts + 1_000L))
        assertFalse(ClipboardManager.shouldPromptSmsCode(false, true, ts, ts + 1_000L))
        assertFalse(ClipboardManager.shouldPromptSmsCode(true, false, ts, ts + 1_000L))
        val afterWindow = ts + ClipboardManager.SMS_CODE_SUGGESTION_MS
        assertFalse(ClipboardManager.shouldPromptSmsCode(true, true, ts, afterWindow))
    }

    @Test
    fun smsGate_requiresListeningPromptAndSms() {
        assertTrue(ClipboardManager.smsCodeGateOpen(true, true, true))
        // 关监听／关提示条后验证码偏好仍开，接收器也不得提取写回。
        assertFalse(ClipboardManager.smsCodeGateOpen(false, true, true))
        assertFalse(ClipboardManager.smsCodeGateOpen(true, false, true))
        assertFalse(ClipboardManager.smsCodeGateOpen(true, true, false))
    }

    // ── F-5ed0e146c3：不覆盖用户近期非空剪贴板 ──

    @Test
    fun preserveClip_recentUserContentKept() {
        val now = 1_000_000L
        fun preserve(
            own: Boolean = false,
            sensitive: Boolean = false,
            content: Boolean = true,
            ts: Long = now - 60_000L,
        ) = VerificationCodeSmsReceiver.preserveExistingClip(
            own, sensitive, content, ts, now,
        )
        assertTrue(preserve()) // 1 分钟前复制的非空内容
        assertTrue(preserve(ts = now + 60_000L)) // 未来时间戳（时钟偏差）
        assertTrue(preserve(ts = -1L)) // 时间戳未知
        assertTrue(preserve(sensitive = true, ts = now - 86_400_000L)) // 敏感一律保留
        assertFalse(preserve(ts = now - VerificationCodeSmsReceiver.RECENT_CLIP_PRESERVE_MS))
        assertFalse(preserve(own = true)) // 自家上一条码可覆盖
        assertFalse(preserve(content = false)) // 空剪贴板可覆盖
    }

    @Test
    fun smsSender_personalMobileAndEmptyRejected() {
        // 发件人不可认证，只能形态过滤：个人手机号与空发件人不认，
        // 服务号／106 网关／字母签名号放行（仍非认证，见接收器注释）。
        val plausible = { address: String? ->
            VerificationCodeSmsReceiver.isPlausibleCodeSender(address)
        }
        assertFalse(plausible(null))
        assertFalse(plausible(""))
        assertFalse(plausible("13800138000"))
        assertFalse(plausible("+8613800138000"))
        assertFalse(plausible("8613800138000"))
        assertTrue(plausible("1069000012345678"))
        assertTrue(plausible("95588"))
        assertTrue(plausible("10086"))
        assertTrue(plausible("BANK"))
    }

    // ── F-272c3c9ef9：重置遗漏 prefs 与统计全清 ──

    @Test
    fun resetPrefs_includePreviouslyMissedFiles() {
        for (name in listOf("ai_prefs", "jev_memory_prefs", "keyboard_menu", "prism_appearance")) {
            assertTrue("重置白名单须含 $name", name in AppReset.RESET_PREFS_NAMES)
        }
    }

    @Test
    fun inputStats_clearAllForResetWipesMemoryAndFile() {
        val filesDir = Files.createTempDirectory("stats-reset").toFile()
        try {
            InputStats.resetForTest()
            InputStats.configure(filesDir)
            // 导入一份带终身字数的状态并落盘
            assertTrue(
                InputStats.importJson(
                    """{"version":1,"lifetimeChars":12345,"days":{}}""",
                ),
            )
            InputStats.flush()
            val statsFile = File(File(filesDir, "input_stats"), InputStats.STATS_FILE)
            assertTrue(statsFile.isFile)
            assertEquals(12345L, InputStats.rank().xp)

            assertTrue(InputStats.clearAllForReset(filesDir))
            assertFalse(statsFile.exists())
            assertEquals(0L, InputStats.rank().xp)
        } finally {
            InputStats.resetForTest()
            filesDir.deleteRecursively()
        }
    }
}
