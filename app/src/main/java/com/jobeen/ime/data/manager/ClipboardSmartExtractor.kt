// SPDX-License-Identifier: GPL-3.0-only

package com.jobeen.ime.data.manager

import java.util.Locale

/** 多实体种类（与 上游 ClipboardSmartExtractor.SmartClipKind 同名）。 */
enum class SmartClipKind(val label: String) {
    OTP_CODE("验证码"),
    PICKUP_CODE("取件码"),
    TRACKING_NUMBER("快递单号"),
    URL("链接"),
    PHONE("号码"),
    EMAIL("邮箱"),
    ADDRESS("地址"),
}

/** 从剪贴板文字里抽出的一个实体：种类＋值＋胶囊上显示的短标签。 */
data class SmartClipExtraction(
    val kind: SmartClipKind,
    val extractedValue: String,
    val chipLabel: String,
)

/**
 * 剪贴板多实体提取（纯函数，可单测）：从用户手动复制的文字里提取
 * 取件码、验证码、快递单号、网址、邮箱、电话、地址，供顶栏双胶囊
 * （仅实体＋全文）展示。剪贴板触发（要先复制），不读短信。
 *
 * 规则移植自 上游 v4.0.2
 * `app/src/main/java/com/typefree/ime/ime/clipboard/ClipboardSmartExtractor.kt`
 * （dengxuezhao，tag v4.0.2）：实体种类、优先级（取件码 →
 * 验证码 → 快递单号 → 网址 → 邮箱 → 电话 → 地址）、各正则与诱饵
 * 排除（年份 2020–2035、日期形取件码、11 位手机号不算单号）均与
 * 上游一致；`extractPrimary` 取首个实体。
 *
 * Jime 与上游不同的三处（不照搬上游短处）：
 * 1. 验证码分支不走上游的先中先得（firstOrNull），改走 Jime 自身的
 *    [VerificationCodeExtractor]（上游 口径：关键词锚定＋诱饵排除＋
 *    两码打平不显示），全项目只有一套验证码规则。
 * 2. 胶囊标签不用上游的 emoji 前缀（Jime 工具栏 Canvas 药丸只画纯文本）。
 * 3. 过期与留存不用上游的 45 秒 pill／无限期历史：pill 沿 Jime 现有
 *    5 分钟提示窗，剪贴板内容本身不删（那是用户的剪贴板）；短信路
 *    写回的码另按 上游 双层过期（提示 3 分钟、剪贴板 10 分钟）。
 *
 * 隐私：只读调用方传进来的剪贴板文本，不碰短信、不写磁盘、不记日志。
 */
object ClipboardSmartExtractor {

    private val PICKUP_KEYWORDS_REGEX = Regex(
        "(取件码|提货码|取货码|菜鸟驿站|丰巢|妈妈驿站|兔喜|快宝|快递柜|丰巢柜|驿站|凭码|请凭)",
        RegexOption.IGNORE_CASE,
    )
    // 带横杠的货架取件码：3-2-1048、A05-2019、12-4088、B2-1-809。
    private val HYPHENATED_PICKUP_REGEX = Regex(
        "(?<![A-Za-z0-9\\-])([A-Za-z0-9]{1,4}(?:-[A-Za-z0-9]{1,6}){1,2})(?![A-Za-z0-9\\-])",
    )
    // 柜机取件码：425666、A2048、884216（取件码／凭码之后 4–8 位）。
    private val CABINET_PICKUP_REGEX = Regex(
        "(?:取件码|提货码|取货码|凭码|请凭)[:：\\s]*([A-Za-z]?\\d{4,8}|\\d{4,8})(?!\\d)",
    )
    private val OTP_CANDIDATE_REGEX = Regex("(?<!\\d)(\\d{4,8})(?!\\d)")

    // 快递单号：顺丰 SF、京东 JD、圆通 YT、极兔 JT、EMS，或单号上下文。
    private val EXPLICIT_CARRIER_TRACKING_REGEX = Regex(
        "(?<![A-Za-z0-9])(SF\\d{12,15}|JD[A-Z0-9]{11,15}|YT\\d{13,15}|JT\\d{13,15}|E[A-Z]\\d{9}CN)(?![A-Za-z0-9])",
        RegexOption.IGNORE_CASE,
    )
    private val CONTEXT_TRACKING_REGEX = Regex(
        "(?:快递单号|运单号|物流单号|单号|中通|韵达|申通|圆通|顺丰|京东快递|极兔|邮政)[:：\\s]*([A-Za-z0-9]{10,20})",
    )

    private val URL_REGEX = Regex("https?://[^\\s<>\"'，。！？；：）】\\]]+", RegexOption.IGNORE_CASE)
    private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}")
    private val CN_MOBILE_REGEX = Regex("(?<!\\d)(?:\\+?86[-\\s]?)?(1[3-9]\\d[-\\s]?\\d{4}[-\\s]?\\d{4})(?!\\d)")

    private val ADDRESS_HINT_REGEX = Regex("(收货地址|收件地址|详细地址|寄件地址|地址[:：]|收件人|联系电话|手机[:：])")
    private val CN_ADDRESS_SEGMENT_REGEX = Regex(
        "((?:北京|上海|天津|重庆|[\\u4e00-\\u9fa5]{2,5}(?:省|自治区|特别行政区))?[\\u4e00-\\u9fa5]{2,7}(?:市|州|盟|区|县)[\\u4e00-\\u9fa50-9A-Za-z\\-号弄幢栋单元室楼层路街巷道院村镇乡大厦广场中心苑园城湾]{4,45})",
    )

    /** 按优先级抽出全部不重复实体（同一值只出一次）。 */
    fun extractAll(rawText: String): List<SmartClipExtraction> {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return emptyList()

        val results = mutableListOf<SmartClipExtraction>()
        val seenValues = mutableSetOf<String>()

        fun addUnique(kind: SmartClipKind, value: String, chipLabel: String) {
            val clean = value.trim()
            if (clean.isNotEmpty() && seenValues.add(clean)) {
                results.add(SmartClipExtraction(kind, clean, chipLabel))
            }
        }

        // 1. 取件码（菜鸟 3-2-1048、丰巢 425666 等；取件码优先于验证码）。
        if (PICKUP_KEYWORDS_REGEX.containsMatchIn(trimmed)) {
            HYPHENATED_PICKUP_REGEX.findAll(trimmed).forEach { matchResult ->
                val candidate = matchResult.groupValues[1]
                // 须含数字、不是日期（2026-11-10）。
                val looksLikeDate = Regex("^20\\d{2}-\\d{1,2}-\\d{1,2}$").matches(candidate)
                if (candidate.any { it.isDigit() } && !looksLikeDate) {
                    addUnique(SmartClipKind.PICKUP_CODE, candidate, "取件码 $candidate")
                }
            }
            CABINET_PICKUP_REGEX.findAll(trimmed).forEach { matchResult ->
                val candidate = matchResult.groupValues[1]
                if (candidate.isNotBlank()) {
                    addUnique(SmartClipKind.PICKUP_CODE, candidate, "取件码 $candidate")
                }
            }
            if (results.none { it.kind == SmartClipKind.PICKUP_CODE }) {
                val fallbackDigitCode = OTP_CANDIDATE_REGEX.findAll(trimmed)
                    .map { it.groupValues[1] }
                    .firstOrNull { candidate ->
                        !(candidate.length == 4 && candidate.toIntOrNull() in 2020..2035)
                    }
                if (fallbackDigitCode != null) {
                    addUnique(SmartClipKind.PICKUP_CODE, fallbackDigitCode, "取件码 $fallbackDigitCode")
                }
            }
        }

        // 2. 验证码：走 Jime 自身抽取器（上游 口径），不是上游先中先得。
        //    与已认领的实体同一串数字时不重复出：抽取器会把取件码
        //    "3-2-1048" 拼成 "321048" 当验证码候选，它已是取件码实体，
        //    不能再出一个 OTP 实体（按码值去重，同一个码只出一个 pill）。
        VerificationCodeExtractor.extract(trimmed)?.let { code ->
            val codeDigits = code.filter { it.isDigit() }
            val restatesClaimed = results.any { claimed ->
                claimed.extractedValue.filter { it.isDigit() } == codeDigits
            }
            if (!restatesClaimed) {
                addUnique(SmartClipKind.OTP_CODE, code, "仅填 $code")
            }
        }

        // 3. 快递单号（SF／JD／YT／JT／EMS，或单号上下文）。
        EXPLICIT_CARRIER_TRACKING_REGEX.findAll(trimmed).forEach { matchResult ->
            val tracking = matchResult.groupValues[1].uppercase(Locale.US)
            val shortLabel = if (tracking.length > 12) tracking.take(10) + "…" else tracking
            addUnique(SmartClipKind.TRACKING_NUMBER, tracking, "单号 $shortLabel")
        }
        CONTEXT_TRACKING_REGEX.findAll(trimmed).forEach { matchResult ->
            val tracking = matchResult.groupValues[1]
            // 11 位手机号不算单号。
            val isPhone = tracking.length == 11 && tracking.startsWith("1") && tracking.all { it.isDigit() }
            if (!isPhone && tracking.count { it.isDigit() } >= 8) {
                val shortLabel = if (tracking.length > 12) tracking.take(10) + "…" else tracking
                addUnique(SmartClipKind.TRACKING_NUMBER, tracking, "单号 $shortLabel")
            }
        }

        // 4. 网址。
        URL_REGEX.findAll(trimmed).forEach { matchResult ->
            val url = matchResult.value.trimEnd('.', ',', ';', ')', ']', '，', '。', '！', '？', '；', '：', '）', '】')
            if (url.length >= 10) {
                val host = url.removePrefix("https://").removePrefix("http://").substringBefore('/')
                val shortHost = if (host.length > 16) host.take(15) + "…" else host
                addUnique(SmartClipKind.URL, url, shortHost)
            }
        }

        // 5. 邮箱。
        EMAIL_REGEX.findAll(trimmed).forEach { matchResult ->
            val email = matchResult.value
            val shortEmail = if (email.length > 18) email.take(17) + "…" else email
            addUnique(SmartClipKind.EMAIL, email, shortEmail)
        }

        // 6. 手机号（11 位，去分隔符）。
        CN_MOBILE_REGEX.findAll(trimmed).forEach { matchResult ->
            val rawPhone = matchResult.groupValues.getOrNull(1).orEmpty()
            val digitsOnly = rawPhone.filter { it.isDigit() }
            if (digitsOnly.length == 11) {
                addUnique(SmartClipKind.PHONE, digitsOnly, digitsOnly)
            }
        }

        // 7. 收货地址（多字段联系／寄件信息里、有电话或地址提示词时才抽）。
        val hasPhoneOrHint = results.any { it.kind == SmartClipKind.PHONE } ||
            ADDRESS_HINT_REGEX.containsMatchIn(trimmed)
        if (hasPhoneOrHint) {
            CN_ADDRESS_SEGMENT_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { addr ->
                val cleanAddr = addr.trim()
                if (cleanAddr.length >= 8 && cleanAddr != trimmed) {
                    val shortAddr = if (cleanAddr.length > 12) cleanAddr.take(11) + "…" else cleanAddr
                    addUnique(SmartClipKind.ADDRESS, cleanAddr, shortAddr)
                }
            }
        }

        return results
    }

    /** 最高优先级的那一个实体，没有返回 null。 */
    fun extractPrimary(rawText: String): SmartClipExtraction? = extractAll(rawText).firstOrNull()
}
