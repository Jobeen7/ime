package com.jobeen.ime.base.deeplink

import com.jobeen.ime.ui.screen.catalogPageKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** WO52 4.2：deep link 路由逐项单测（别名表 24 项＋特例＋目录直配＋解析口径）。 */
class DeepLinkRouterTest {

    private fun resolve(uri: String) =
        DeepLinkRouter.resolve(DeepLinkRouter.ACTION_VIEW, uri)

    private fun pageOf(uri: String): String? = resolve(uri)?.pageKey

    // ---- 解析口径 ----

    @Test
    fun `non view action is discarded`() {
        assertNull(DeepLinkRouter.resolve("android.intent.action.SEND", "jime://com.jobeen.ime/rime"))
        assertNull(DeepLinkRouter.resolve(null, "jime://com.jobeen.ime/rime"))
    }

    @Test
    fun `empty data string is discarded`() {
        assertNull(DeepLinkRouter.resolve(DeepLinkRouter.ACTION_VIEW, null))
        assertNull(DeepLinkRouter.resolve(DeepLinkRouter.ACTION_VIEW, ""))
    }

    @Test
    fun `wrong scheme or host is discarded`() {
        assertNull(pageOf("other://com.jobeen.ime/rime"))
        assertNull(pageOf("jime://other.host/rime"))
        assertNull(pageOf("not-a-uri"))
    }

    @Test
    fun `scheme is case-insensitive`() {
        assertEquals("rime", pageOf("JIME://com.jobeen.ime/rime"))
        assertEquals("rime", pageOf("Jime://com.jobeen.ime/rime"))
    }

    @Test
    fun `trailing slash is stripped`() {
        assertEquals("rime", pageOf("jime://com.jobeen.ime/rime/"))
        assertEquals("rime", pageOf("jime://com.jobeen.ime/rime///"))
    }

    @Test
    fun `empty path is discarded`() {
        assertNull(pageOf("jime://com.jobeen.ime"))
        assertNull(pageOf("jime://com.jobeen.ime/"))
    }

    @Test
    fun `query key and value are both decoded`() {
        val target = resolve("jime://com.jobeen.ime/rime?id=42&name=a+b&x=%26")!!
        assertEquals("42", target.params["id"])
        // 值与键同口径解码（2026-11-16 N9）：+ 先换 %2B 再解码，
        // 故值里的 + 仍是字面加号；%26 解成 &。
        assertEquals("a+b", target.params["name"])
        assertEquals("&", target.params["x"])
        // 值里的 %20 解成空格、中文 %XX 解成原文。
        val target2 = resolve(
            "jime://com.jobeen.ime/rime?title=%E4%B8%AD%E6%96%87%20a",
        )!!
        assertEquals("中文 a", target2.params["title"])
    }

    @Test
    fun `query key plus stays plus per spec`() {
        // 单子口径：键 URLDecoder.decode 前 + 先换成 %2B，
        // 故键里的 + 解出来仍是 +，不是空格。
        val target = resolve("jime://com.jobeen.ime/rime?my+key=v")!!
        assertEquals("v", target.params["my+key"])
        assertNull(target.params["my key"])
        // %20 照常解成空格。
        val target2 = resolve("jime://com.jobeen.ime/rime?my%20key=v")!!
        assertEquals("v", target2.params["my key"])
    }

    @Test
    fun `empty query gives empty params`() {
        assertEquals(emptyMap<String, String>(), resolve("jime://com.jobeen.ime/rime")!!.params)
    }

    @Test
    fun `key without value gives empty value`() {
        assertEquals("", resolve("jime://com.jobeen.ime/rime?flag")!!.params["flag"])
    }

    // ---- 2 特例 ----

    @Test
    fun `symbol actions go to symbol page with kind param`() {
        // 直达对应种类符号页，不落无符号入口的键盘设置列表（核查 B1）；
        // 种类经 params 的 action 透传给分发层。
        val numeric = resolve(
            "jime://com.jobeen.ime/keyboardSettings?action=numericSymbols",
        )
        assertEquals("symbol_bar", numeric?.pageKey)
        assertEquals("numericSymbols", numeric?.params?.get("action"))
        val t9 = resolve("jime://com.jobeen.ime/keyboardSettings?action=t9Symbols")
        assertEquals("symbol_bar", t9?.pageKey)
        assertEquals("t9Symbols", t9?.params?.get("action"))
    }

    // 敏感页深链禁达（安全审计 F-41a9932cc1／F-5ccb7e0765）：
    // BROWSABLE 深链任何应用／网页都能发，剪贴板／常用语（含带 id
    // 直达条目、clipboard?action=phrase 特例）一律不路由。
    @Test
    fun `sensitive pages do not navigate from deep links`() {
        for (uri in listOf(
            "jime://com.jobeen.ime/clipboard",
            "jime://com.jobeen.ime/clipboard?id=7",
            "jime://com.jobeen.ime/clipboard?action=phrase",
            "jime://com.jobeen.ime/clipboard?action=clipboard&id=7",
            "jime://com.jobeen.ime/phrase",
            "jime://com.jobeen.ime/phrase?id=123",
            "jime://com.jobeen.ime/backup",
            "jime://com.jobeen.ime/files",
            "jime://com.jobeen.ime/finder",
            "jime://com.jobeen.ime/userdict",
            "jime://com.jobeen.ime/remoteStorage",
            "jime://com.jobeen.ime/ai",
        )) {
            assertNull(uri, pageOf(uri))
        }
    }

    // ---- 别名（断言其中 10 项非敏感别名） ----

    @Test
    fun `ten aliases map to pages`() {
        val expected = mapOf(
            "inputSchema" to "schema",
            "keyboardSettings" to "keyboard",
            // M1：子页别名不再抹到父页——inputBehavior 指键盘设置
            // BEHAVIOR 分类、feedback 指 SOUND 分类（按键反馈在
            // 该分类）、fonts 指字体页直达，各走 SettingsRoutes
            // 的直达目标；appearance 是旧外观深链改道（分类列表页
            // 已删，直达应用外观页）。
            "inputBehavior" to "keyboard_behavior",
            "feedback" to "keyboard_sound",
            "fonts" to "fonts",
            "keyboardSkins" to "skin",
            "toolbar" to "toolbar",
            "symbolBar" to "symbol_bar",
            "rime" to "rime",
            "appearance" to "app_appearance",
        )
        assertEquals(10, expected.size)
        for ((alias, page) in expected) {
            assertEquals(
                "alias $alias",
                page,
                pageOf("jime://com.jobeen.ime/$alias"),
            )
        }
        // typingPractice 已定不做：不导航。
        assertNull(pageOf("jime://com.jobeen.ime/typingPractice"))
    }

    // ---- 回落 ----

    @Test
    fun `fallback bx0 ids map to pages`() {
        // files／ai 是敏感页，深链禁达（见上），不在此列。
        val expected = mapOf(
            "skins" to "skin",
            "keyboardMenu" to "keyboardMenu",
        )
        for ((id, page) in expected) {
            assertEquals("fallback $id", page, pageOf("jime://com.jobeen.ime/$id"))
        }
    }

    @Test
    fun `catalog keys route directly`() {
        // 深链键集与目录 22 键一致（含 settings_hub 与 keyboard_sound）；
        // 已删的 scripts／skin_editor 两键不再路由（见下）。
        val keys = catalogPageKeys()
        assertEquals(22, keys.size)
        // 目录直配同样过敏感页门：敏感键不路由，其余直达自身。
        // voice（服务商密钥配置）与 stats（个人使用数据）同按敏感口径。
        val sensitive = setOf(
            "clipboard", "phrase", "backup", "files", "userdict", "ai",
            "voice", "stats",
        )
        for (key in keys) {
            if (key in sensitive) {
                assertNull(key, pageOf("jime://com.jobeen.ime/$key"))
            } else {
                assertEquals(key, pageOf("jime://com.jobeen.ime/$key"))
            }
        }
    }

    @Test
    fun `ghost catalog keys do not navigate`() {
        assertNull(pageOf("jime://com.jobeen.ime/scripts"))
        assertNull(pageOf("jime://com.jobeen.ime/skin_editor"))
    }

    @Test
    fun `settled not-to-do pages do not navigate`() {
        assertNull(pageOf("jime://com.jobeen.ime/pro"))
        assertNull(pageOf("jime://com.jobeen.ime/keyboardPreview"))
        assertNull(pageOf("jime://com.jobeen.ime/appIcon"))
    }

    @Test
    fun `unknown path does not navigate`() {
        assertNull(pageOf("jime://com.jobeen.ime/noSuchPage"))
    }

    // ---- 页签／工具键（m1＋B2 回归） ----

    @Test
    fun `dock and utility keys resolve to their pages`() {
        // m1：about／home／settings 在页内路由存在、深链却返回
        // null；修后各路由到自身页键。about 还是键盘面板“关于”
        // 入口发的深链（PanelAction.About）。word_creation 可直接
        // 写用户词库，按敏感口径深链禁达（页内入口不受影响）。
        assertEquals("about", pageOf("jime://com.jobeen.ime/about"))
        assertEquals("home", pageOf("jime://com.jobeen.ime/home"))
        assertEquals("settings", pageOf("jime://com.jobeen.ime/settings"))
        assertNull(pageOf("jime://com.jobeen.ime/word_creation"))
        assertNull(pageOf("jime://com.jobeen.ime/voice"))
        assertNull(pageOf("jime://com.jobeen.ime/stats"))
    }
}
