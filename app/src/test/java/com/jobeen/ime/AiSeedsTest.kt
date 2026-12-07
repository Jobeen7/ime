// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime

import com.jobeen.ime.data.database.AiSeeds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AI 种子数据单测（WO52 9.1）：数量／名称／关键值／引用闭合。
 * 4 条系统提示词（翻译／润色／改语气／回复）正文与 purpose 为原文
 * （2026-12-01 他令换成原文）；其余种子措辞为 Jime 自写（B-C-1）。
 * 例外：润色正文第 2 条 2026-12-01 他令补“并补全缺失的标点”，已偏离
 * 原文（见 AiSeeds.kt 头注释）。
 * 本单测只断关键字段与引用关系，不全文比对正文。
 */
class AiSeedsTest {

    @Test
    fun counts() {
        assertEquals(2, AiSeeds.providers.size)
        assertEquals(2, AiSeeds.models.size)
        assertEquals(6, AiSeeds.systemPrompts.size)
        assertEquals(4, AiSeeds.userPrompts.size)
        assertEquals(5, AiSeeds.instructions.size)
    }

    @Test
    fun deepSeekProvider() {
        val provider = AiSeeds.providers.first { it.name == "DeepSeek" }
        assertEquals("DeepSeek", provider.name)
        assertEquals("https://api.deepseek.com", provider.baseURL)
        assertEquals("v1", provider.apiPath)
        assertEquals(64000, provider.contextWindow)
        assertEquals(60.0, provider.requestTimeout, 0.0)
        assertEquals("", provider.apiToken)
        assertTrue(provider.isDefault)
        assertTrue(provider.isBuiltIn)
        assertEquals(AiSeeds.DEEPSEEK_MODEL_ROW_ID, provider.defaultModelId)
    }

    @Test
    fun glmProvider() {
        // GLM（智谱）取值出处：智谱开放文档 API 定价页
        // https://docs.bigmodel.cn/cn/guide/start/pricing ，2026-11-30
        // 核实：GLM-4.7-Flash 上下文 200K、输入／输出均免费；
        // OpenAI 兼容地址 https://open.bigmodel.cn/api/paas/v4/chat/completions。
        val provider = AiSeeds.providers.first { it.name == "GLM" }
        assertEquals(AiSeeds.GLM_PROVIDER_ID, provider.id)
        assertEquals("https://open.bigmodel.cn", provider.baseURL)
        assertEquals("api/paas/v4", provider.apiPath)
        assertEquals(200000, provider.contextWindow)
        assertEquals(60.0, provider.requestTimeout, 0.0)
        assertEquals("", provider.apiToken)
        assertTrue(!provider.isDefault)
        assertTrue(provider.isBuiltIn)
        assertEquals(AiSeeds.GLM_MODEL_ROW_ID, provider.defaultModelId)
    }

    @Test
    fun deepSeekModel() {
        val model = AiSeeds.models.first { it.providerId == AiSeeds.DEEPSEEK_PROVIDER_ID }
        assertEquals(AiSeeds.DEEPSEEK_PROVIDER_ID, model.providerId)
        assertEquals("deepseek-v4-flash", model.modelID)
        assertEquals("deepseek-v4-flash", model.displayName)
    }

    @Test
    fun glmModel() {
        val model = AiSeeds.models.first { it.providerId == AiSeeds.GLM_PROVIDER_ID }
        assertEquals(AiSeeds.GLM_PROVIDER_ID, model.providerId)
        assertEquals("glm-4.7-flash", model.modelID)
        assertEquals("glm-4.7-flash", model.displayName)
    }

    @Test
    fun instructionsBindGlm() {
        // 5 条内置指令全部显式绑 GLM（2026-11-30 他令换 GLM）。
        assertEquals(
            listOf(AiSeeds.GLM_PROVIDER_ID, AiSeeds.GLM_PROVIDER_ID, AiSeeds.GLM_PROVIDER_ID, AiSeeds.GLM_PROVIDER_ID, AiSeeds.GLM_PROVIDER_ID),
            AiSeeds.instructions.map { it.providerID },
        )
    }

    @Test
    fun systemPromptNamesAndDefaults() {
        val names = AiSeeds.systemPrompts.map { it.name }
        assertEquals(listOf("无 System Prompt", "翻译", "润色", "改语气", "回复", "场景回复"), names)
        val defaults = AiSeeds.systemPrompts.filter { it.isDefault }
        assertEquals(listOf("无 System Prompt"), defaults.map { it.name })
        assertTrue(AiSeeds.systemPrompts.first { it.name == "无 System Prompt" }.body.isEmpty())
        val translate = AiSeeds.systemPrompts.first { it.name == "翻译" }
        assertTrue(translate.body.startsWith("你是一名专业翻译"))
        assertTrue(translate.purpose.contains("互译"))
        val polish = AiSeeds.systemPrompts.first { it.name == "润色" }
        assertTrue(polish.body.startsWith("你是一名写作编辑"))
        // 润色正文已偏离原文：2026-12-01 他令，第 2 条补“并补全缺失的标点”。
        assertTrue(polish.body.contains("并补全缺失的标点"))
    }

    @Test
    fun userPromptTemplates() {
        val names = AiSeeds.userPrompts.map { it.name }
        assertEquals(listOf("无 User Prompt", "系统剪贴板", "选中文本", "对方消息"), names)
        val defaults = AiSeeds.userPrompts.filter { it.isDefault }
        assertEquals(listOf("无 User Prompt"), defaults.map { it.name })
        assertEquals("{{input}}", AiSeeds.userPrompts.first { it.name == "无 User Prompt" }.templateBody)
        assertEquals(
            "{{input}}\n\n{{pasteboardContent}}",
            AiSeeds.userPrompts.first { it.name == "系统剪贴板" }.templateBody,
        )
        assertEquals(
            "{{input}}\n\n{{selectedText}}",
            AiSeeds.userPrompts.first { it.name == "选中文本" }.templateBody,
        )
        assertEquals(
            "{{memoryContext}}对方发来的消息：\n{{input}}",
            AiSeeds.userPrompts.first { it.name == "对方消息" }.templateBody,
        )
    }

    @Test
    fun instructionReferencesResolve() {
        val sysIds = AiSeeds.systemPrompts.map { it.id }.toSet()
        val userIds = AiSeeds.userPrompts.map { it.id }.toSet()
        val providerIds = AiSeeds.providers.map { it.id }.toSet()
        assertEquals(listOf("翻译", "润色", "改写语气", "回复", "场景回复"), AiSeeds.instructions.map { it.name })
        for (ins in AiSeeds.instructions) {
            assertTrue("指令 ${ins.name} 的 systemPromptID 须指向已播种的系统提示词",
                ins.systemPromptID in sysIds)
            assertTrue("指令 ${ins.name} 的 userPromptID 须指向已播种的用户提示词",
                ins.userPromptID in userIds)
            assertTrue("指令 ${ins.name} 的 providerID 须指向已播种的服务商",
                ins.providerID in providerIds)
        }
        assertEquals(
            "翻译剪贴板里的文字",
            AiSeeds.instructions.first { it.name == "翻译" }.detail,
        )
        assertEquals(
            "替剪贴板消息拟回复",
            AiSeeds.instructions.first { it.name == "回复" }.detail,
        )
    }

    @Test
    fun sortOrderIsSeedOrder() {
        assertEquals(
            AiSeeds.systemPrompts.map { it.sort },
            AiSeeds.systemPrompts.map { it.sort }.sorted(),
        )
        assertEquals(
            AiSeeds.instructions.map { it.sort },
            AiSeeds.instructions.map { it.sort }.sorted(),
        )
    }
}
