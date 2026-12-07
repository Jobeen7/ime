// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import com.jobeen.ime.base.speech.cloud.PluginMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 云端语音插件列表行：2026-12-08 域名隐藏——行显示模型只含名／版本／状态，
 * 不含域名。Compose 主机无渲染手段，钉的是列表行抽出的纯函数
 * [cloudPluginRowDisplay]；行内排版仍须真机验收。
 */
class CloudVoicePluginsRowTest {

    private fun doubaoMeta() = PluginMeta(
        id = "builtin.doubao",
        version = "1.4",
        hosts = listOf("openspeech.bytedance.com"),
        capabilities = listOf("voice"),
    )

    private fun nlsMeta() = PluginMeta(
        id = "builtin.nls",
        version = "1.0",
        hosts = listOf(
            "nls-meta.cn-shanghai.aliyuncs.com",
            "nls-gateway-cn-shanghai.aliyuncs.com",
        ),
        capabilities = listOf("voice"),
    )

    private fun tencentMeta() = PluginMeta(
        id = "builtin.tencent",
        version = "1.1",
        hosts = listOf("asr.cloud.tencent.com"),
        capabilities = listOf("voice"),
    )

    @Test
    fun rowHidesHostsKeepsVersionAndPreferred() {
        val row = cloudPluginRowDisplay(
            plugin = doubaoMeta(),
            displayName = "豆包",
            isPreferred = true,
            budgetDisabled = false,
            missingKeys = false,
        )
        assertEquals("豆包", row.name)
        assertEquals("1.4", row.version)
        assertTrue(row.isBuiltin)
        assertTrue(row.isPreferred)
        assertFalse(row.toString().contains("openspeech.bytedance.com"))
    }

    @Test
    fun rowHidesMultipleLongHosts() {
        val row = cloudPluginRowDisplay(
            plugin = nlsMeta(),
            displayName = "阿里云",
            isPreferred = false,
            budgetDisabled = false,
            missingKeys = false,
        )
        assertEquals("阿里云", row.name)
        assertEquals("1.0", row.version)
        assertTrue(row.isBuiltin)
        assertFalse(row.toString().contains("nls-meta.cn-shanghai.aliyuncs.com"))
        assertFalse(row.toString().contains("nls-gateway-cn-shanghai.aliyuncs.com"))
    }

    @Test
    fun rowKeepsMissingKeysState() {
        val row = cloudPluginRowDisplay(
            plugin = tencentMeta(),
            displayName = "腾讯",
            isPreferred = false,
            budgetDisabled = false,
            missingKeys = true,
        )
        assertEquals("腾讯", row.name)
        assertEquals("1.1", row.version)
        assertTrue(row.missingKeys)
        assertFalse(row.toString().contains("asr.cloud.tencent.com"))
    }
}
