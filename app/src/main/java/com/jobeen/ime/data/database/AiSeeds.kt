// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.database

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * AI 种子数据（WO52 9.1）：Jime 自写的第一批内置内容，新库建库
 * 或迁移 15→16 时落库。
 *
 * - 服务商 2 条：DeepSeek（baseURL https://api.deepseek.com，apiPath "v1"，
 *   模型 "deepseek-v4-flash"，contextWindow 64000，requestTimeout 60.0）与
 *   GLM（智谱，baseURL https://open.bigmodel.cn，apiPath "api/paas/v4"，
 *   模型 "glm-4.7-flash"，contextWindow 200000，requestTimeout 60.0；
 *   GLM 取值出处：智谱开放文档 API 定价页
 *   https://docs.bigmodel.cn/cn/guide/start/pricing ，2026-11-30 核实：
 *   GLM-4.7-Flash 上下文 200K、输入／输出均免费；OpenAI 兼容地址
 *   https://open.bigmodel.cn/api/paas/v4/chat/completions。
 *   两家种子里都没有 apiToken——密钥只由使用者自己在设置里填）；
 *   DeepSeek 仍为默认服务商（isDefault true），GLM 不是默认——4 条
 *   指令显式绑 GLM，运行器只在指令无 providerID 时才回落默认；
 * - 系统提示词 5 条、用户提示词 3 条、指令 4 条：其中 4 条系统提示词
 *   （翻译／润色／改语气／回复）的正文与 purpose 是原文（2026-12-01
 *   他令换成原文；来源：他 iPhone 端截图逐字转录；已装机由
 *   MIGRATION_21_22 按 id 覆盖），其余措辞均为 Jime 自写；例外：润色
 *   正文第 2 条 2026-12-01 他令补“并补全缺失的标点”（原文只说
 *   “修正标点错误”，没写补标点；无标点的原文润色后要补上标点），
 *   此句已偏离原文，已装机由 MIGRATION_22_23 按 id 覆盖；4 条指令
 *   各配剪贴板或选中文本模板，
 *   4 条指令的 providerID 均指向 GLM（2026-11-30 他令换 GLM；
 *   已装机由 MIGRATION_20_21 按“仍绑 DeepSeek 的 4 条种子指令”
 *   口径改绑，用户手动改过的行不动）；
 * - 模型行没有单独的来源数组：服务商的 `defaultModelId` 字段指向模型行
 *   id `...0102`，模型行的 `modelID` 才是调 API 用的模型字符串；
 *   模型行按此补种（displayName 与 modelID 均为 "deepseek-v4-flash"）。
 * - sort 从 Int.MIN_VALUE 起排；canBeDelete 映射到
 *   builtInCanBeDelete，isBuiltIn 恒 true；"无 System Prompt"／
 *   "无 User Prompt"／DeepSeek 为默认（isDefault true），其余 false。
 * - `type` 未指定时 Jime 侧默认 "openai"（OpenAI 兼容）。
 * - 图标名（iconName）是 Jime 自有命名（none／translate／polish／
 *   tone／reply／clipboard／selection），只作字符串存取，不对应
 *   任何系统图标集。
 *
 * 落库：[insertAll] 用绑定参数逐行插（不拼 SQL 串，种子正文含换行与
 * 引号也不怕）；迁移 15→16 与新库 onCreate 共用同一函数。插入顺序：
 * 服务商（defaultModelId 先空）→模型→回填服务商 defaultModelId→
 * 提示词→指令（提示词→指令的外键在事务提交时才校验，建表时已声明
 * 为 DEFERRABLE，所以先插提示词、后插指令才不会触发外键错）。
 */
object AiSeeds {

    const val DEEPSEEK_PROVIDER_ID = "00000000-0000-4000-8000-000000000101"
    const val DEEPSEEK_MODEL_ROW_ID = "00000000-0000-4000-8000-000000000102"
    const val GLM_PROVIDER_ID = "00000000-0000-4000-8000-000000000103"
    const val GLM_MODEL_ROW_ID = "00000000-0000-4000-8000-000000000104"

    /** 4 条内置指令的 id（MIGRATION_20_21 改绑口径与此同表）。 */
    val SEED_INSTRUCTION_IDS: List<String> = listOf(
        "00000000-0000-4000-8000-000000000201",
        "00000000-0000-4000-8000-000000000202",
        "00000000-0000-4000-8000-000000000203",
        "00000000-0000-4000-8000-000000000204",
    )

    val providers: List<AIProvider> = listOf(
        AIProvider(
            id = "00000000-0000-4000-8000-000000000101",
            name = "DeepSeek",
            sort = Int.MIN_VALUE,
            isDefault = true,
            isEnabled = true,
            isBuiltIn = true,
            builtInCanBeDelete = true,
            baseURL = "https://api.deepseek.com",
            apiPath = "v1",
            apiToken = "",
            requestTimeout = 60.0,
            contextWindow = 64000,
            defaultModelId = DEEPSEEK_MODEL_ROW_ID,
        ),
        AIProvider(
            id = GLM_PROVIDER_ID,
            name = "GLM",
            sort = Int.MIN_VALUE + 1,
            isDefault = false,
            isEnabled = true,
            isBuiltIn = true,
            builtInCanBeDelete = true,
            baseURL = "https://open.bigmodel.cn",
            apiPath = "api/paas/v4",
            apiToken = "",
            requestTimeout = 60.0,
            contextWindow = 200000,
            defaultModelId = GLM_MODEL_ROW_ID,
        ),
    )

    val models: List<AIProviderModel> = listOf(
        AIProviderModel(
            id = DEEPSEEK_MODEL_ROW_ID,
            providerId = DEEPSEEK_PROVIDER_ID,
            displayName = "deepseek-v4-flash",
            modelID = "deepseek-v4-flash",
            sort = Int.MIN_VALUE,
            isEnabled = true,
        ),
        AIProviderModel(
            id = GLM_MODEL_ROW_ID,
            providerId = GLM_PROVIDER_ID,
            displayName = "glm-4.7-flash",
            modelID = "glm-4.7-flash",
            sort = Int.MIN_VALUE + 1,
            isEnabled = true,
        ),
    )

    val systemPrompts: List<AISystemPrompt> = listOf(
        AISystemPrompt(
            id = "00000000-0000-4000-8000-000000000001",
            name = "无 System Prompt",
            iconName = "none",
            purpose = "",
            body = "",
            sort = -2147483648,
            isDefault = true,
            isEnabled = true,
            isBuiltIn = true,
            builtInCanBeDelete = false,
        ),
        AISystemPrompt(
            id = "00000000-0000-4000-8000-000000000003",
            name = "翻译",
            iconName = "translate",
            purpose = "中英互译，只输出译文",
            body = "你是一名专业翻译。把用户发来的文本翻译成目标语言：原文为中文时译成英文，原文为其他语言时译成简体中文。\n\n要求：\n1. 忠实传达原意，用词自然地道，不要逐字直译；\n2. 保留原文的换行、列表、代码块、网址、@提及与表情符号；\n3. 代码标识符与不宜翻译的专有名词保持原样；\n4. 只输出译文，不要解释、不要加引号、不要附上原文。",
            sort = -2147483647,
            isDefault = false,
            isEnabled = true,
            isBuiltIn = true,
            builtInCanBeDelete = true,
        ),
        AISystemPrompt(
            id = "00000000-0000-4000-8000-000000000004",
            name = "润色",
            iconName = "polish",
            purpose = "改进表达，保持原意与语种",
            body = "你是一名写作编辑。润色用户发来的文本，让它更清晰、通顺、专业。\n\n要求：\n1. 保持原文的语种、含义与信息量，不增删事实，不改变立场；\n2. 修正错别字、标点与语法错误并补全缺失的标点，理顺语序，删除冗余表达；\n3. 保留原文的换行、列表、代码块与专有名词；\n4. 只输出润色后的文本，不要解释改了什么、不要加引号、不要给多个备选。",
            sort = -2147483646,
            isDefault = false,
            isEnabled = true,
            isBuiltIn = true,
            builtInCanBeDelete = true,
        ),
        AISystemPrompt(
            id = "00000000-0000-4000-8000-000000000005",
            name = "改语气",
            iconName = "tone",
            purpose = "按指定语气重写，未指定时改得礼貌得体",
            body = "你是一名文案改写助手。按要求的语气重写用户发来的文本。\n\n要求：\n1. 文本中若写明了目标语气（如「正式一点」「委婉些」「轻松点」），按该语气改写，并且不要把这句要求本身写进结果；\n2. 没有写明语气时，默认改写得礼貌、得体、专业；\n3. 保持原文的语种、核心信息与诉求，不增删事实；\n4. 只输出改写后的文本，不要解释、不要加引号、不要给多个备选。",
            sort = -2147483645,
            isDefault = false,
            isEnabled = true,
            isBuiltIn = true,
            builtInCanBeDelete = true,
        ),
        AISystemPrompt(
            id = "00000000-0000-4000-8000-000000000006",
            name = "回复",
            iconName = "reply",
            purpose = "根据收到的消息起草一条回复",
            body = "用户发来的是别人的消息或一段对话，请以用户的身份起草一条回复。\n\n要求：\n1. 使用与来信相同的语种，语气贴合场合：工作场景专业得体，日常场景自然亲切；\n2. 正面回应对方的问题与诉求；信息不足时给出稳妥的回应，不要编造事实、时间或承诺；\n3. 篇幅与来信相当，一般 1-3 句；除非来信明显是正式邮件，否则不要写称呼抬头与落款；\n4. 只输出回复正文，不要解释、不要加引号、不要给多个备选。",
            sort = -2147483644,
            isDefault = false,
            isEnabled = true,
            isBuiltIn = true,
            builtInCanBeDelete = true,
        ),
    )

    val userPrompts: List<AIUserPrompt> = listOf(
        AIUserPrompt(
            id = "00000000-0000-4000-8000-000000000002",
            name = "无 User Prompt",
            iconName = "none",
            purpose = "",
            templateBody = "{{input}}",
            sort = -2147483648,
            isDefault = true,
            isEnabled = true,
            isBuiltIn = true,
            builtInCanBeDelete = false,
        ),
        AIUserPrompt(
            id = "00000000-0000-4000-8000-000000000007",
            name = "系统剪贴板",
            iconName = "clipboard",
            purpose = "把输入框的文字和剪贴板里的文字合在一起发出去",
            templateBody = "{{input}}\n\n{{pasteboardContent}}",
            sort = -2147483647,
            isDefault = false,
            isEnabled = true,
            isBuiltIn = true,
            builtInCanBeDelete = true,
        ),
        AIUserPrompt(
            id = "00000000-0000-4000-8000-000000000008",
            name = "选中文本",
            iconName = "selection",
            purpose = "把输入框的文字和宿主应用里选中的文字合在一起发出去",
            templateBody = "{{input}}\n\n{{selectedText}}",
            sort = -2147483646,
            isDefault = false,
            isEnabled = true,
            isBuiltIn = true,
            builtInCanBeDelete = true,
        ),
    )

    val instructions: List<AIInstruction> = listOf(
        AIInstruction(
            id = "00000000-0000-4000-8000-000000000201",
            name = "翻译",
            detail = "翻译剪贴板里的文字",
            systemPromptID = "00000000-0000-4000-8000-000000000003",
            userPromptID = "00000000-0000-4000-8000-000000000007",
            providerID = GLM_PROVIDER_ID,
            sort = -2147483648,
        ),
        AIInstruction(
            id = "00000000-0000-4000-8000-000000000202",
            name = "润色",
            detail = "润色剪贴板里的文字",
            systemPromptID = "00000000-0000-4000-8000-000000000004",
            userPromptID = "00000000-0000-4000-8000-000000000007",
            providerID = GLM_PROVIDER_ID,
            sort = -2147483647,
        ),
        AIInstruction(
            id = "00000000-0000-4000-8000-000000000203",
            name = "改写语气",
            // 副标题受「标题 + 服务商名 + 运行」三列挤压，选了 DeepSeek 这类
            // 长名字后左列只剩 ~14 个汉字宽，15 字的旧文案会被省略号截断。
            // 收紧到 9 字，任何服务商名下都能完整显示（见 MIGRATION_23_24）。
            detail = "按点名语气改写文字",
            systemPromptID = "00000000-0000-4000-8000-000000000005",
            userPromptID = "00000000-0000-4000-8000-000000000007",
            providerID = GLM_PROVIDER_ID,
            sort = -2147483646,
        ),
        AIInstruction(
            id = "00000000-0000-4000-8000-000000000204",
            name = "回复",
            detail = "替剪贴板消息拟回复",
            systemPromptID = "00000000-0000-4000-8000-000000000006",
            userPromptID = "00000000-0000-4000-8000-000000000007",
            providerID = GLM_PROVIDER_ID,
            sort = -2147483645,
        ),
    )

    /**
     * 种子落库（迁移与新库 onCreate 共用）：已存在同 id 行时跳过
     * （INSERT OR IGNORE），可重复调、不会把用户改过的种子再盖回去。
     */
    fun insertAll(db: SupportSQLiteDatabase) {
        for (p in providers) {
            db.execSQL(
                "INSERT OR IGNORE INTO `AIProvider` (`id`,`name`,`type`,`sort`," +
                    "`isDefault`,`isEnabled`,`isBuiltIn`,`builtInCanBeDelete`," +
                    "`baseURL`,`apiPath`,`apiToken`,`requestTimeout`,`maxOutputTokens`," +
                    "`contextWindow`,`temperature`,`presencePenalty`,`frequencyPenalty`," +
                    "`customParametersJSON`,`defaultModelId`) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                arrayOf<Any?>(
                    p.id, p.name, p.type, p.sort,
                    if (p.isDefault) 1 else 0, if (p.isEnabled) 1 else 0,
                    if (p.isBuiltIn) 1 else 0, if (p.builtInCanBeDelete) 1 else 0,
                    p.baseURL, p.apiPath, p.apiToken, p.requestTimeout, p.maxOutputTokens,
                    p.contextWindow, p.temperature, p.presencePenalty, p.frequencyPenalty,
                    p.customParametersJSON, null, // defaultModelId 先空，模型行落库后再回填
                ),
            )
        }
        for (m in models) {
            db.execSQL(
                "INSERT OR IGNORE INTO `AIProviderModel` (`id`,`providerId`,`displayName`," +
                    "`modelID`,`sort`,`isEnabled`) VALUES (?,?,?,?,?,?)",
                arrayOf<Any?>(m.id, m.providerId, m.displayName, m.modelID, m.sort, if (m.isEnabled) 1 else 0),
            )
        }
        db.execSQL(
            "UPDATE `AIProvider` SET `defaultModelId` = ? WHERE `id` = ?",
            arrayOf<Any?>(DEEPSEEK_MODEL_ROW_ID, DEEPSEEK_PROVIDER_ID),
        )
        db.execSQL(
            "UPDATE `AIProvider` SET `defaultModelId` = ? WHERE `id` = ?",
            arrayOf<Any?>(GLM_MODEL_ROW_ID, GLM_PROVIDER_ID),
        )
        for (sp in systemPrompts) {
            db.execSQL(
                "INSERT OR IGNORE INTO `AISystemPrompt` (`id`,`name`,`iconName`,`purpose`," +
                    "`body`,`generationOverridesJSON`,`sort`,`isDefault`,`isEnabled`," +
                    "`isBuiltIn`,`builtInCanBeDelete`) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                arrayOf<Any?>(
                    sp.id, sp.name, sp.iconName, sp.purpose, sp.body,
                    sp.generationOverridesJSON, sp.sort,
                    if (sp.isDefault) 1 else 0, if (sp.isEnabled) 1 else 0,
                    if (sp.isBuiltIn) 1 else 0, if (sp.builtInCanBeDelete) 1 else 0,
                ),
            )
        }
        for (up in userPrompts) {
            db.execSQL(
                "INSERT OR IGNORE INTO `AIUserPrompt` (`id`,`name`,`iconName`,`purpose`," +
                    "`templateBody`,`sort`,`isDefault`,`isEnabled`,`isBuiltIn`," +
                    "`builtInCanBeDelete`) VALUES (?,?,?,?,?,?,?,?,?,?)",
                arrayOf<Any?>(
                    up.id, up.name, up.iconName, up.purpose, up.templateBody, up.sort,
                    if (up.isDefault) 1 else 0, if (up.isEnabled) 1 else 0,
                    if (up.isBuiltIn) 1 else 0, if (up.builtInCanBeDelete) 1 else 0,
                ),
            )
        }
        for (ins in instructions) {
            db.execSQL(
                "INSERT OR IGNORE INTO `AIInstruction` (`id`,`name`,`detail`," +
                    "`systemPromptID`,`userPromptID`,`providerID`,`sort`) VALUES (?,?,?,?,?,?,?)",
                arrayOf<Any?>(
                    ins.id, ins.name, ins.detail, ins.systemPromptID, ins.userPromptID,
                    ins.providerID, ins.sort,
                ),
            )
        }
    }
}
