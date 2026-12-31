// SPDX-License-Identifier: GPL-3.0-only

package com.jobeen.ime.data.manager

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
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
 * ClipboardManager 的剪贴板监听认出登记过的码，把码送上提示条。
 *
 * 隐私：短信正文只用来提取验证码（[VerificationCodeExtractor.extract]），
 * 正文不存、不记日志、不外发、不进剪贴板历史；写进剪贴板的只有码本身。
 * 只处理新到短信，不读历史短信。
 *
 * 前置门（缺一不可）：依赖链监听 → 提示条 → 「自动提取验证码」
 * 三级全开（[ClipboardManager.isSmsCodeGateOpen]，与设置页开关
 * enabled 同链；只看验证码开关时，关监听后仍会写码且到期清除
 * 无人调度），且系统已授 RECEIVE_SMS 运行时权限。
 *
 * 发件人无法认证（F-5ed0e146c3）：短信协议与系统广播都不提供
 * 发件人真实性证明（号码可伪造、签名无校验），本接收器能做的
 * 只有形态过滤——个人手机号发来的「验证码」不认（正规验证码
 * 走服务号／106 网关／字母签名号，见 [isPlausibleCodeSender]）、
 * 多段短信发件人不一致不认；过滤后仍可能有伪造服务号短信，
 * 故写回前
 * 先看现有剪贴板——用户近期复制的非空内容、或标了敏感的内容，
 * 一律不覆盖（本次码不上提示，用户仍可从短信本身读码）；只有
 * 空剪贴板、旧内容、或自家上一条码才被码替换。写回前先向
 * ClipboardManager 登记码，监听侧只认登记、标签不作凭据
 * （F-25bbaafa6d，标签可被别的 App 伪造）。
 *
 * 已知限制（Android 17）：WebOTP 格式短信对非豁免接收方延迟 3 小时，
 * Jime 不是默认短信/助手/companion 应用，延迟照打；常规短信在当前
 * targetSdk 36 下暂不延迟。时效须真机验证，见交付报告。
 */
class VerificationCodeSmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION ||
            !ClipboardManager.isSmsCodeGateOpen(context) ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) !=
                PackageManager.PERMISSION_GRANTED
        ) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        // 发件人形态过滤（见类注释）：多段须同一发件人，且须是
        // 服务号形态；个人手机号发的验证码一律不提取、不上提示。
        val senders = messages.map { it.originatingAddress }.distinct()
        if (senders.size != 1 || !isPlausibleCodeSender(senders.single())) return
        val body = messages.joinToString("") { it.messageBody.orEmpty() }
        val code = VerificationCodeExtractor.extract(body) ?: return
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
            as android.content.ClipboardManager
        // 不覆盖用户近期复制的非空剪贴板（F-5ed0e146c3）
        if (shouldPreserveExistingClip(clipboard)) return
        val clip = ClipData.newPlainText(CLIP_LABEL, code)
        clip.description.extras = PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
        // 先登记再写回：监听回调到达时登记已在（同进程）
        ClipboardManager.markSmsCodeWritten(code)
        clipboard.setPrimaryClip(clip)
    }

    /**
     * 现有剪贴板是否须保留：读不到（后台限制等）按无内容处理、
     * 照常写回——与监听侧读不到即跳过的口径不同，这里读不到
     * 若一律放弃，功能在读剪贴板受限的机型上会整体失效。
     * 敏感 clip 不读文本，只看标记与条目数。
     */
    private fun shouldPreserveExistingClip(
        clipboard: android.content.ClipboardManager,
    ): Boolean {
        val existing = runCatching { clipboard.primaryClip }.getOrNull() ?: return false
        if (existing.itemCount == 0) return false
        val description = existing.description
        val sensitive = description?.extras
            ?.getBoolean("android.content.extra.IS_SENSITIVE") == true
        val item = existing.getItemAt(0)
        val hasContent = sensitive ||
            !item?.text.isNullOrBlank() ||
            item?.uri != null ||
            item?.intent != null
        val timestamp = if (Build.VERSION.SDK_INT >= 26) {
            description?.timestamp?.takeIf { it > 0 } ?: -1L
        } else {
            -1L
        }
        return preserveExistingClip(
            isOwnLabel = description?.label?.toString() == CLIP_LABEL,
            isSensitive = sensitive,
            hasContent = hasContent,
            timestamp = timestamp,
            now = System.currentTimeMillis(),
        )
    }

    companion object {
        /** 自家验证码剪贴板标签：只是标记，监听侧凭登记认码、不凭标签。 */
        const val CLIP_LABEL = "jime_verification_code"

        /** 用户复制后多久内不被短信码覆盖（F-5ed0e146c3）。 */
        internal const val RECENT_CLIP_PRESERVE_MS = 5 * 60_000L

        /** 个人手机号形态（大陆 11 位，可带 +86／86 前缀）。 */
        private val PERSONAL_MOBILE_REGEX = Regex("^(?:\\+?86)?1[3-9]\\d{9}$")

        /**
         * 发件人是否可能是正规验证码发送方（纯判定，可单测）：
         * 空发件人不认；个人手机号不认——正规验证码由服务号
         * （95／10086 类）、106 网关号或字母签名号发出，个人号
         * 发「验证码」只可能是冒充／钓鱼。注意这只是形态过滤，
         * 不是发件人认证：服务号同样可被伪造（见类注释）。
         */
        internal fun isPlausibleCodeSender(address: String?): Boolean {
            val sender = address?.trim().orEmpty()
            if (sender.isEmpty()) return false
            return !PERSONAL_MOBILE_REGEX.matches(sender)
        }

        /**
         * 是否保留现有剪贴板（纯判定，可单测）：空内容、自家上一
         * 条码可覆盖；敏感内容一律保留；时间戳未知（低版本或来源
         * 未写）按近期处理保留；其余按 [RECENT_CLIP_PRESERVE_MS]
         * 窗判，未来时间戳（时钟偏差）同样保留。
         */
        internal fun preserveExistingClip(
            isOwnLabel: Boolean,
            isSensitive: Boolean,
            hasContent: Boolean,
            timestamp: Long,
            now: Long,
        ): Boolean {
            if (!hasContent || isOwnLabel) return false
            if (isSensitive) return true
            if (timestamp <= 0) return true
            return now - timestamp < RECENT_CLIP_PRESERVE_MS
        }
    }
}
