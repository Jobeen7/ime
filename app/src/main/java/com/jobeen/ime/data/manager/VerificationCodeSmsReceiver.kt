// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.manager

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PersistableBundle
import android.provider.Telephony
import androidx.core.content.ContextCompat

/**
 * 短信验证码自动提取（接收器）：机制移植自 上游 1.16.8
 * `clipboard/VerificationCodeSmsReceiver.kt:13-33`（Cyletix，tag 1.16.8，
 * commit 1da5128d）。
 *
 * 链路：新短信到达 → 系统发 SMS_RECEIVED 广播 → 本接收器提取验证码 →
 * 只把 4–8 位数字本身写进系统剪贴板（标 IS_SENSITIVE）→
 * ClipboardManager 的剪贴板监听认出自家标签，把码送上提示条。
 *
 * 隐私：短信正文只用来提取验证码（[VerificationCodeExtractor.extract]），
 * 正文不存、不记日志、不外发、不进剪贴板历史；写进剪贴板的只有码本身。
 * 只处理新到短信，不读历史短信。
 *
 * 前置门（缺一不可）：剪贴板设置里「新短信验证码自动复制」开关开，
 * 且系统已授 RECEIVE_SMS 运行时权限。
 *
 * 已知限制（Android 17）：WebOTP 格式短信对非豁免接收方延迟 3 小时，
 * Jime 不是默认短信/助手/companion 应用，延迟照打；常规短信在当前
 * targetSdk 36 下暂不延迟。时效须真机验证，见交付报告。
 */
class VerificationCodeSmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION ||
            !ClipboardManager.isSmsCodeEnabled(context) ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) !=
                PackageManager.PERMISSION_GRANTED
        ) return
        val body = Telephony.Sms.Intents.getMessagesFromIntent(intent)
            .joinToString("") { it.messageBody.orEmpty() }
        val code = VerificationCodeExtractor.extract(body) ?: return
        val clip = ClipData.newPlainText(CLIP_LABEL, code)
        clip.description.extras = PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
            as android.content.ClipboardManager
        clipboard.setPrimaryClip(clip)
    }

    companion object {
        /** 自家验证码剪贴板标签：监听侧只认这个标签的码，不读任意敏感内容。 */
        const val CLIP_LABEL = "jime_verification_code"
    }
}
