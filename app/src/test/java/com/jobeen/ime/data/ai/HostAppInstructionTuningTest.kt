// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.ai

import com.jobeen.ime.data.database.AiSeeds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 按宿主应用调指令（纯函数）：包名 → 类别 → 微调语。 */
class HostAppInstructionTuningTest {

    @Test
    fun chatPackagesMapped() {
        // 上游 16 个聊天应用全在表里。
        for (pkg in listOf(
            "com.tencent.mm",
            "com.tencent.mobileqq",
            "com.tencent.tim",
            "com.tencent.wework",
            "com.ss.android.lark",
            "com.larksuite.suite",
            "com.alibaba.android.rimet",
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "tw.nekomimi.nekogram",
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.discord",
            "com.Slack",
            "jp.naver.line.android",
            "com.facebook.orca",
        )) {
            assertEquals(pkg, HostAppInstructionTuning.HostAppCategory.CHAT, HostAppInstructionTuning.categoryFor(pkg))
        }
    }

    @Test
    fun socialPackagesMapped() {
        // 上游 8 个社交应用全在表里。
        for (pkg in listOf(
            "com.xingin.xhs",
            "com.ss.android.ugc.aweme",
            "com.dianping.v1",
            "com.sina.weibo",
            "tv.danmaku.bili",
            "com.zhihu.android",
            "com.smile.gifmaker",
            "com.taobao.idlefish",
        )) {
            assertEquals(pkg, HostAppInstructionTuning.HostAppCategory.SOCIAL, HostAppInstructionTuning.categoryFor(pkg))
        }
    }

    @Test
    fun mailPackagesMapped() {
        for (pkg in listOf(
            "com.google.android.gm",
            "com.microsoft.office.outlook",
            "com.samsung.android.email",
            "com.tencent.androidqqmail",
            "com.netease.mail",
        )) {
            assertEquals(pkg, HostAppInstructionTuning.HostAppCategory.MAIL, HostAppInstructionTuning.categoryFor(pkg))
        }
    }

    @Test
    fun unknownOrBlankIsOther() {
        assertEquals(
            HostAppInstructionTuning.HostAppCategory.OTHER,
            HostAppInstructionTuning.categoryFor("com.example.unknown"),
        )
        assertEquals(
            HostAppInstructionTuning.HostAppCategory.OTHER,
            HostAppInstructionTuning.categoryFor(""),
        )
    }

    @Test
    fun allFifteenSuffixesPresentAndDistinct() {
        // 5 条指令 × 3 类应用都有微调语，且同一指令在三类里各不相同。
        val ids = listOf(
            HostAppInstructionTuning.TRANSLATE_ID,
            HostAppInstructionTuning.POLISH_ID,
            HostAppInstructionTuning.RETONE_ID,
            HostAppInstructionTuning.REPLY_ID,
            HostAppInstructionTuning.SCENARIO_REPLY_ID,
        )
        val categories = listOf(
            HostAppInstructionTuning.HostAppCategory.CHAT,
            HostAppInstructionTuning.HostAppCategory.SOCIAL,
            HostAppInstructionTuning.HostAppCategory.MAIL,
        )
        for (id in ids) {
            val suffixes = categories.map { HostAppInstructionTuning.tuningSuffixFor(it, id) }
            assertTrue("指令 $id 三类都应有微调语", suffixes.all { it.isNotBlank() })
            assertEquals("指令 $id 三类微调语应各不相同", 3, suffixes.distinct().size)
        }
        // 未知类别／自定义指令不微调。
        assertEquals(
            "",
            HostAppInstructionTuning.tuningSuffixFor(
                HostAppInstructionTuning.HostAppCategory.OTHER,
                HostAppInstructionTuning.REPLY_ID,
            ),
        )
        assertEquals(
            "",
            HostAppInstructionTuning.tuningSuffixFor(
                HostAppInstructionTuning.HostAppCategory.CHAT,
                "00000000-0000-4000-8000-000000000299",
            ),
        )
    }

    @Test
    fun scenarioReplyIdMatchesSeed() {
        // 调指令用的场景回复 ID 必须与种子指令 ID 是同一个，否则微调落不到场景回复上。
        assertEquals(
            AiSeeds.SCENARIO_REPLY_ID,
            HostAppInstructionTuning.SCENARIO_REPLY_ID,
        )
    }

    @Test
    fun tunedSystemPromptAppendsOrPreserves() {
        val body = "系统提示词原文"
        val tuned = HostAppInstructionTuning.tunedSystemPrompt(
            body, "com.tencent.mm", HostAppInstructionTuning.REPLY_ID,
        )
        assertTrue(tuned.startsWith(body))
        assertTrue(tuned.contains("聊天应用"))
        // 未知宿主原样返回。
        assertEquals(
            body,
            HostAppInstructionTuning.tunedSystemPrompt(body, "", HostAppInstructionTuning.REPLY_ID),
        )
        assertEquals(
            body,
            HostAppInstructionTuning.tunedSystemPrompt(
                body, "com.example.unknown", HostAppInstructionTuning.REPLY_ID,
            ),
        )
    }
}
