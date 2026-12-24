// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Assert.fail

/**
 * 设置行风格统一守卫（2026-12-08 全 app 一次全量）。
 * 标准口径（Hime v0.0.1.34 共享组件）：行最小高 50dp、单行纵向 15.5dp、
 * 双行 8dp、卡内横向 24dp（GroupCard 提供、行传 0）、标题 callout 16sp/21、
 * 副标题 footnote 13sp/18 secondaryLabel、标题副标题间距 2dp、
 * 行间分隔线 0.5dp（相对内容列：无图标行 0、有图标行 40dp）、
 * 组标题卡内 headline 17/22、通栏按钮默认 48dp、底部 reserve 104dp。
 * 钉死本批改到的 109 项偏离不再回潮；主机无 Robolectric，守卫读源码是现有做法。
 * 故意未钉：三路在改文件里的偏离（PrismThemePage、CloudVoice、Candidate、
 * Clipboard、KeyboardSettings、UserDict、AboutScreen、ScreenComponent），
 * 那三路落袋后再补。
 */
class RowStyleUnificationGuardTest {

    private fun sourceFile(relative: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(6) {
            val current = dir ?: return@repeat
            val candidate = File(current, relative)
            if (candidate.isFile) return candidate
            dir = current.parentFile
        }
        fail("找不到 $relative（user.dir=${System.getProperty("user.dir")}）")
        error("unreachable")
    }

    private fun textOf(relative: String): String =
        sourceFile(relative).readText()

    private fun countOf(text: String, needle: String): Int =
        text.split(needle).size - 1

    private fun screen(name: String): String = textOf(
        "app/src/main/java/com/jobeen/ime/ui/screen/$name",
    )

    /** 通栏按钮不再传 height 实参：44dp／46dp 全部去掉，用默认 48dp。 */
    @Test
    fun wideButtons_haveNoExplicitHeight() {
        listOf(
            "SchemaSettingsScreen.kt",
            "ToolbarScreen.kt",
            "WordCreationScreen.kt",
        ).forEach { name ->
            val text = screen(name)
            assertEquals(name, 0, countOf(text, "height = 44.dp"))
            assertEquals(name, 0, countOf(text, "height = 46.dp"))
        }
    }

    /** 键盘菜单分隔线起点 54dp 已统一为 48dp；方案页删除钮不再用 scale 缩放。 */
    @Test
    fun dividerInsetsAndDeleteIconSize_areStandard() {
        assertEquals(
            0,
            countOf(screen("KeyboardMenuSettingsScreen.kt"), "startInset = 54.dp"),
        )
        assertEquals(
            0,
            countOf(screen("SchemaSettingsScreen.kt"), "scale(0.8f)"),
        )
    }

    /** 常用语／造词的 PrismTextField 不再传 16dp shape，用默认 12dp。 */
    @Test
    fun textFields_useDefaultShape() {
        assertEquals(
            0,
            countOf(screen("PhraseSettingsScreen.kt"), "shapes.medium"),
        )
        assertEquals(
            0,
            countOf(screen("WordCreationScreen.kt"), "shapes.medium"),
        )
    }

    /** 常用语页 M3 Switch 死 import 已删。 */
    @Test
    fun phraseScreen_hasNoDeadSwitchImport() {
        assertEquals(
            0,
            countOf(screen("PhraseSettingsScreen.kt"), "material3.Switch"),
        )
    }

    /** 行间分隔线已补：AI／语音／Rime／方案更新／工具栏五页行间不再是 0 条。 */
    @Test
    fun rowDividers_arePresent() {
        assertTrue(countOf(screen("AiSettingsScreen.kt"), "GroupDivider()") >= 5)
        // 语音页已分三组卡，组界代替一条分隔线，卡内分隔线 2 条。
        assertTrue(countOf(screen("VoiceSettingsScreen.kt"), "GroupDivider()") >= 2)
        assertTrue(countOf(screen("RimeScreen.kt"), "GroupDivider()") >= 4)
        assertTrue(countOf(screen("SchemeUpdateScreen.kt"), "GroupDivider()") >= 5)
        assertTrue(countOf(screen("ToolbarScreen.kt"), "GroupDivider()") >= 2)
    }

    /** 日志顶栏 4 个动作全是 PrismIconButton，不再有 M3 IconButton。 */
    @Test
    fun logScreen_topActionsUsePrismIconButton() {
        val text = screen("LogScreen.kt")
        val all = countOf(text, "IconButton(")
        val prism = countOf(text, "PrismIconButton(")
        assertEquals(4, prism)
        assertEquals(0, all - prism)
    }

    /** 方案更新 UpdateInfoRow 不再用 bodyMedium 14sp，标题／值走 body 17sp。 */
    @Test
    fun schemeUpdateRows_useBodyText() {
        assertEquals(0, countOf(screen("SchemeUpdateScreen.kt"), "bodyMedium"))
    }

    /** 方案页行内标题／副标题间距 4dp→2dp（5 处），工具栏名／id 块补 2dp 间距。 */
    @Test
    fun titleSubtitleGap_isTwoDp() {
        assertTrue(
            countOf(screen("SchemaSettingsScreen.kt"), "height(2.dp)") >= 5,
        )
        assertEquals(1, countOf(screen("ToolbarScreen.kt"), "height(2.dp)"))
    }

    /** 方案管理页两组组标题卡内（SettingsGroup），不再卡外 SectionHeader。 */
    @Test
    fun schemaManageHeaders_useSectionHeader() {
        val text = screen("SchemaSettingsScreen.kt")
        assertEquals(0, countOf(text, "PrismSectionHeader("))
        assertTrue(text.contains("title = stringResource(R.string.schema_manage_selected)"))
        assertTrue(text.contains("title = stringResource(R.string.schema_manage_all)"))
        assertTrue(!text.contains("stringResource(R.string.schema_manage_all),\n            fontSize = 14.sp"))
    }

    /** 统计总开关行已装进卡片；皮肤页卡圆角保持 26dp 不随改版。 */
    @Test
    fun statsSwitchRowIsCardedAndThemeCardCorner() {
        assertTrue(countOf(screen("InputStatsScreen.kt"), "GroupCard") >= 1)
        assertTrue(
            screen("BuiltinThemeScreen.kt").contains("cornerRadius = 26.dp"),
        )
        assertEquals(
            0,
            countOf(screen("BuiltinThemeScreen.kt"), "cornerRadius = 16.dp"),
        )
    }

    /** 脚手架底部 reserve 104dp（21+62+21），通用/懒列两脚手架同值。 */
    @Test
    fun dockReserve_is104dp() {
        val text = screen("SettingsPage.kt")
        assertTrue(text.contains("ScaffoldDockReserve = 104.dp"))
        assertEquals(2, countOf(text, "bottom = ScaffoldDockReserve"))
        assertEquals(0, countOf(text, "150.dp"))
    }

    /** GlassListCard 补了卡内纵向 6dp，与 PrismCard 一致；PrismRow 最小高 50dp。 */
    @Test
    fun sharedComponents_matchStandard() {
        val components = textOf(
            "app/src/main/java/com/jobeen/ime/ui/theme/prism/PrismComponents.kt",
        )
        assertTrue(components.contains("padding(vertical = 6.dp)"))
        assertTrue(components.contains("最小高 50dp"))
        // 尾随 chevron 16dp、单选触区 48dp、分隔线唯一实现委托。
        assertTrue(components.contains("size: Dp = 16.dp"))
        assertTrue(components.contains("minimumInteractiveComponentSize()"))
        assertTrue(components.contains("PrismRowDivider(startInset = startInset, modifier = modifier)"))
        assertEquals(0, countOf(components, "最小高 44dp"))
        val hub = screen("PrismHubScreen.kt")
        assertEquals(0, countOf(hub, "0.67dp"))
    }
}
