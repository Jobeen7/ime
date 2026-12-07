// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.ai

/**
 * 按宿主应用调指令（纯函数，可单测）：触发 AI 指令（翻译、润色、
 * 改语气、回复、场景回复）时，读当前前台应用的包名，按应用类别
 * 微调指令的语气／风格。只做包名 → 指令微调的映射，不读对话内容、
 * 不读应用内数据——不复现 上游 场景助手“提示词引用了从未填充的上
 * 下文”的假实现。
 *
 * 包名表来源：上游 v4.0.2
 * `app/src/main/java/com/typefree/ime/ime/panels/HelpMeWritePanel.kt:45-92`
 * （HelpWriteChipFilter.IM_CHAT_PACKAGES 16 个聊天应用 +
 * SOCIAL_CONTENT_PACKAGES 8 个社交应用）；邮件类是 Jime 自列的
 * 5 个常见邮箱（上游 该文件里没有邮件表）。
 *
 * 映射表只放这里一处，各指令不散落；未知应用／自定义指令一律
 * 不微调（原系统提示词原样发）。
 */
object HostAppInstructionTuning {

    enum class HostAppCategory {
        CHAT,
        SOCIAL,
        MAIL,
        OTHER,
    }

    /** 聊天应用（上游 IM_CHAT_PACKAGES，16 个）。 */
    private val CHAT_PACKAGES = setOf(
        "com.tencent.mm", // 微信
        "com.tencent.mobileqq", // QQ
        "com.tencent.tim", // TIM
        "com.tencent.wework", // 企业微信
        "com.ss.android.lark", // 飞书
        "com.larksuite.suite", // Lark
        "com.alibaba.android.rimet", // 钉钉
        "org.telegram.messenger", // Telegram
        "org.telegram.messenger.web", // Telegram Web
        "tw.nekomimi.nekogram", // NekoGram
        "com.whatsapp", // WhatsApp
        "com.whatsapp.w4b", // WhatsApp Business
        "com.discord", // Discord
        "com.Slack", // Slack
        "jp.naver.line.android", // LINE
        "com.facebook.orca", // Messenger
    )

    /** 社交／内容应用（上游 SOCIAL_CONTENT_PACKAGES，8 个）。 */
    private val SOCIAL_PACKAGES = setOf(
        "com.xingin.xhs", // 小红书
        "com.ss.android.ugc.aweme", // 抖音
        "com.dianping.v1", // 大众点评
        "com.sina.weibo", // 微博
        "tv.danmaku.bili", // B站
        "com.zhihu.android", // 知乎
        "com.smile.gifmaker", // 快手
        "com.taobao.idlefish", // 闲鱼
    )

    /** 邮件应用（Jime 自列，5 个常见邮箱）。 */
    private val MAIL_PACKAGES = setOf(
        "com.google.android.gm", // Gmail
        "com.microsoft.office.outlook", // Outlook
        "com.samsung.android.email", // 三星邮件
        "com.tencent.androidqqmail", // QQ 邮箱
        "com.netease.mail", // 网易邮箱大师
    )

    /** 5 条内置指令的 seed ID（AiSeeds.instructions，按 ID 认指令，改名也不丢）。 */
    const val TRANSLATE_ID = "00000000-0000-4000-8000-000000000201"
    const val POLISH_ID = "00000000-0000-4000-8000-000000000202"
    const val RETONE_ID = "00000000-0000-4000-8000-000000000203"
    const val REPLY_ID = "00000000-0000-4000-8000-000000000204"
    const val SCENARIO_REPLY_ID = "00000000-0000-4000-8000-000000000205"

    fun categoryFor(packageName: String): HostAppCategory = when {
        packageName.isBlank() -> HostAppCategory.OTHER
        packageName in CHAT_PACKAGES -> HostAppCategory.CHAT
        packageName in SOCIAL_PACKAGES -> HostAppCategory.SOCIAL
        packageName in MAIL_PACKAGES -> HostAppCategory.MAIL
        else -> HostAppCategory.OTHER
    }

    /**
     * 该（类别，指令）的一句微调语；无微调时返回空串。
     * 每条一句话，只调语气／风格，不改指令本身的要求。
     * 场景回复的微调只说“对方是在哪里发来的消息”，不替模型判断
     * 意图与风险（判断由场景回复系统提示词做）。
     */
    fun tuningSuffixFor(category: HostAppCategory, instructionId: String): String = when (category) {
        HostAppCategory.CHAT -> when (instructionId) {
            TRANSLATE_ID -> "当前在聊天应用里：译文保持口语、自然，像平时聊天说话一样。"
            POLISH_ID -> "当前在聊天应用里：只做轻微润色，保留口语味，别改成书面语。"
            RETONE_ID -> "当前在聊天应用里：改得随意、亲切，像朋友间说话。"
            REPLY_ID -> "当前在聊天应用里回复：口吻口语、自然、简短，不要书面语和客套话。"
            SCENARIO_REPLY_ID -> "当前在聊天应用里：对方是在聊天里发来的消息，回复候选按聊天的口吻给。"
            else -> ""
        }
        HostAppCategory.SOCIAL -> when (instructionId) {
            TRANSLATE_ID -> "当前在社交平台：译文轻松、贴近网络表达，但不夸张。"
            POLISH_ID -> "当前在社交平台：润色后轻松活泼，适合发动态。"
            RETONE_ID -> "当前在社交平台：改得轻松活泼，带一点网感。"
            REPLY_ID -> "当前在社交平台回复：轻松活泼，简短，带一点网感但不油腻。"
            SCENARIO_REPLY_ID -> "当前在社交平台：对方是在社交平台发来的消息，回复候选轻松活泼、带一点网感。"
            else -> ""
        }
        HostAppCategory.MAIL -> when (instructionId) {
            TRANSLATE_ID -> "当前在写邮件：译文用正式、规范的书面语。"
            POLISH_ID -> "当前在写邮件：润色后正式、规范、得体。"
            RETONE_ID -> "当前在写邮件：改得正式、礼貌、得体。"
            REPLY_ID -> "当前在邮件里回复：正式、礼貌，用完整句式，称呼与结尾得体。"
            SCENARIO_REPLY_ID -> "当前在写邮件：对方是在邮件里发来的消息，回复候选正式、礼貌、得体。"
            else -> ""
        }
        HostAppCategory.OTHER -> ""
    }

    /**
     * 系统提示词＋宿主微调：有微调时在原 body 后追加一句，无微调
     * 时原样返回。调用方只在已有系统提示词时调本函数——没有系统
     * 提示词的指令不因微调凭空多一条 system 消息。
     */
    fun tunedSystemPrompt(body: String, hostPackage: String, instructionId: String): String {
        val suffix = tuningSuffixFor(categoryFor(hostPackage), instructionId)
        return if (suffix.isEmpty()) body else "$body\n$suffix"
    }
}
