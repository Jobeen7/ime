package com.jobeen.ime.base.deeplink

import com.jobeen.ime.ui.screen.catalogPages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** WO52 4.2：deep link 路由逐项单测（17 别名＋2 特例＋回落 24 入口＋解析口径）。 */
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
        val target = resolve("jime://com.jobeen.ime/phrase?id=42&name=a+b&x=%26")!!
        assertEquals("42", target.params["id"])
        // 值与键同口径解码（2026-11-16 N9）：+ 先换 %2B 再解码，
        // 故值里的 + 仍是字面加号；%26 解成 &。
        assertEquals("a+b", target.params["name"])
        assertEquals("&", target.params["x"])
        // 值里的 %20 解成空格、中文 %XX 解成原文。
        val target2 = resolve(
            "jime://com.jobeen.ime/phrase?title=%E4%B8%AD%E6%96%87%20a",
        )!!
        assertEquals("中文 a", target2.params["title"])
    }

    @Test
    fun `query key plus stays plus per spec`() {
        // 单子口径：键 URLDecoder.decode 前 + 先换成 %2B，
        // 故键里的 + 解出来仍是 +，不是空格。
        val target = resolve("jime://com.jobeen.ime/phrase?my+key=v")!!
        assertEquals("v", target.params["my+key"])
        assertNull(target.params["my key"])
        // %20 照常解成空格。
        val target2 = resolve("jime://com.jobeen.ime/phrase?my%20key=v")!!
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
    fun `keyboard settings with numeric symbols goes to keyboard page`() {
        assertEquals(
            "keyboard",
            pageOf("jime://com.jobeen.ime/keyboardSettings?action=numericSymbols"),
        )
        assertEquals(
            "keyboard",
            pageOf("jime://com.jobeen.ime/keyboardSettings?action=t9Symbols"),
        )
    }

    @Test
    fun `clipboard with phrase action goes to phrase page`() {
        assertEquals(
            "phrase",
            pageOf("jime://com.jobeen.ime/clipboard?action=phrase"),
        )
    }

    @Test
    fun `clipboard without phrase action stays on clipboard page`() {
        assertEquals("clipboard", pageOf("jime://com.jobeen.ime/clipboard"))
        assertEquals(
            "clipboard",
            pageOf("jime://com.jobeen.ime/clipboard?action=clipboard&id=7"),
        )
    }

    @Test
    fun `clipboard id param is passed through for the entry landing`() {
        val target = resolve("jime://com.jobeen.ime/clipboard?id=7")
        assertEquals("clipboard", target?.pageKey)
        assertEquals("7", target?.params?.get("id"))
    }

    // ---- 16 别名 ----

    @Test
    fun `sixteen aliases map to pages`() {
        val expected = mapOf(
            "inputSchema" to "schema",
            "finder" to "files",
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
            "phrase" to "phrase",
            "clipboard" to "clipboard",
            "rime" to "rime",
            "backup" to "backup",
            "remoteStorage" to "userdict",
            "appearance" to "app_appearance",
        )
        assertEquals(15, expected.size)
        for ((alias, page) in expected) {
            assertEquals(
                "alias $alias",
                page,
                pageOf("jime://com.jobeen.ime/$alias"),
            )
        }
        // 第 16 项 typingPractice 已定不做：不导航。
        assertNull(pageOf("jime://com.jobeen.ime/typingPractice"))
    }

    // ---- 回落 ----

    @Test
    fun `fallback bx0 ids map to pages`() {
        val expected = mapOf(
            "skins" to "skin",
            "keyboardMenu" to "keyboardMenu",
            "files" to "files",
            "ai" to "ai",
        )
        for ((id, page) in expected) {
            assertEquals("fallback $id", page, pageOf("jime://com.jobeen.ime/$id"))
        }
    }

    @Test
    fun `catalog keys route directly`() {
        // S1 单源化：深链键表由设置目录派生，与目录 19 键一致；
        // 已删的 scripts／skin_editor 两键不再路由（见下）。
        val keys = catalogPages().map { it.key }
        assertEquals(19, keys.size)
        for (key in keys) {
            assertEquals(key, pageOf("jime://com.jobeen.ime/$key"))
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

    @Test
    fun `phrase id param is carried`() {
        val target = resolve("jime://com.jobeen.ime/phrase?id=123")!!
        assertEquals("phrase", target.pageKey)
        assertEquals("123", target.params["id"])
    }

    // ---- 页签／工具键（m1＋B2 回归） ----

    @Test
    fun `dock and utility keys resolve to their pages`() {
        // m1：about／home／settings／word_creation 在页内路由存在、
        // 深链却返回 null；修后各路由到自身页键。about 还是键盘面板
        // “关于”入口发的深链（PanelAction.About），B2 的 MainActivity
        // 消费者接线后才真正打开关于页。
        assertEquals("about", pageOf("jime://com.jobeen.ime/about"))
        assertEquals("home", pageOf("jime://com.jobeen.ime/home"))
        assertEquals("settings", pageOf("jime://com.jobeen.ime/settings"))
        assertEquals("word_creation", pageOf("jime://com.jobeen.ime/word_creation"))
    }
}
