package com.jobeen.ime.base.deeplink

import com.jobeen.ime.ui.screen.catalogPageKeys as directoryPageKeys
import java.net.URLDecoder

/**
 * jime:// deep link 路由（WO52 4.2）：纯解析＋路由，可主机单测。
 *
 * scheme `jime://`，host `com.jobeen.ime`；MainActivity 为
 * singleTask，onCreate 与 onNewIntent 均走同一路由函数。
 *
 * 解析口径（与对端口径一致）：
 * - 非 ACTION_VIEW 直接丢弃；getDataString() 为空返回；
 *   URI 解析失败返回；scheme 大小写不敏感；
 * - path 去尾部 `/`、取首个 `/` 之后的子串；
 * - query 按 `&` 切、`=` 切键值，键 URLDecoder.decode(UTF-8)
 *   （`+` 先换成 `%2B`），值取 `=` 之后原文；空 query 得空 Map；
 * - 取 `action` 键供特例判断。
 *
 * 路由优先级：① keyboardSettings＋numericSymbols/t9Symbols →
 * 对应种类的符号页（action 参数透传给分发层定种类）；② 别名表；
 * ③ 回落目录页键直配；
 * 敏感页在出口统一拦下（见下）。
 *
 * 敏感页不走深链（安全审计 F-41a9932cc1／F-5ccb7e0765）：MainActivity
 * 是 BROWSABLE，任何应用／网页都能发 jime:// 链接；剪贴板、常用语、
 * 备份、方案文件、用户词库、AI（含令牌）页一律不路由，深链只到
 * 普通设置页。应用内导航不经本路由，不受影响。
 * 另 typingPractice／keyboardPreview／appIcon／pro 已定不做，
 * 不导航。
 */
object DeepLinkRouter {

    const val SCHEME = "jime"
    const val HOST = "com.jobeen.ime"
    const val ACTION_VIEW = "android.intent.action.VIEW"

    data class Target(val pageKey: String, val params: Map<String, String>)

    /**
     * dr.a 别名表（15 项）＋ bx0 路由 id 回落（4 项）＋页签／工具键
     * （5 项），值＝SettingsRoutes 页键。子页键直接指直达目标，不再
     * 抹到父页：fonts→fonts（字体页直达）、inputBehavior→
     * keyboard_behavior、feedback→keyboard_sound（按键反馈在 SOUND
     * 分类）；appearance→app_appearance（旧外观深链改道：分类列表
     * 页已删，直达应用外观页）；typingPractice／pro／
     * keyboardPreview／appIcon 不在表内（不导航）。
     */
    private val aliasToPageKey: Map<String, String> = mapOf(
        // dr.a 别名
        "inputSchema" to "schema",
        "finder" to "files",
        "keyboardSettings" to "keyboard",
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
        // 旧外观深链改道（2026-12-08）：外观分类列表页已删，旧
        // `jime://com.jobeen.ime/appearance` 直达应用外观页。
        "appearance" to "app_appearance",
        // bx0 回落 id（别名表未覆盖的）
        "skins" to "skin",
        "keyboardMenu" to "keyboardMenu",
        "files" to "files",
        "ai" to "ai",
        // 页签／工具键：目录外但页内路由存在（m1），此前返回 null。
        // about 是底栏页签 3；home 回主页 MainActivity；settings 与
        // 主页「设置」行、键盘菜单「设置」同落点：设置二级页
        // （SettingsRoutes 侧 settings／settings_hub 同目标）；
        // word_creation 是造词页。settings_hub 同时登记在目录键内，
        // 别名保留使两种写法都直达。
        "about" to "about",
        "home" to "home",
        "settings" to "settings",
        "settings_hub" to "settings_hub",
        "word_creation" to "word_creation",
    )

    /** 目录页键直配（S1 单源化）：由设置目录派生，不另手写键表；幽灵键随之消失。 */
    private val catalogPageKeys: Set<String> = directoryPageKeys()

    /**
     * 深链禁达的敏感页键（别名、目录直配、特例三路统一在此拦）：
     * 剪贴板／常用语／备份／文件／用户词库／命令面板含用户数据或
     * 服务商密钥；语音页含云语音服务商与插件密钥配置，造词页可
     * 直接写入用户词库，输入统计是个人使用数据——同按敏感口径
     * 禁达，浏览器深链一律落主页。
     */
    private val sensitivePageKeys: Set<String> = setOf(
        "clipboard", "phrase", "backup", "files", "userdict", "ai",
        "voice", "word_creation", "stats",
    )

    fun resolve(action: String?, dataString: String?): Target? {
        if (action != ACTION_VIEW) return null
        if (dataString.isNullOrEmpty()) return null
        val parsed = parseUri(dataString) ?: return null
        if (!parsed.scheme.equals(SCHEME, ignoreCase = true)) return null
        if (!parsed.host.equals(HOST, ignoreCase = true)) return null
        val routeId = parsed.path.trimEnd('/').substringAfter('/', "")
        if (routeId.isEmpty()) return null
        val params = parseQuery(parsed.query)
        val actionParam = params["action"]
        // 特例：数字／九宫格符号入口直达对应种类的符号页。
        // 旧落点键盘设置列表已排除输入行为分类，落页无符号行、
        // 到不了目标（2026-12-16 核查 B1）；种类由 params 的
        // action 透传，SettingsRoutes 据此传 EXTRA_KIND。
        // （旧特例 clipboard?action=phrase → 常用语页已随敏感页
        // 禁达一并去掉。）
        val pageKey = if (routeId == "keyboardSettings" &&
            (actionParam == "numericSymbols" || actionParam == "t9Symbols")
        ) {
            "symbol_bar"
        } else {
            aliasToPageKey[routeId]
                ?: if (routeId in catalogPageKeys) routeId else return null
        }
        if (pageKey in sensitivePageKeys) return null
        return Target(pageKey, params)
    }

    private data class ParsedUri(val scheme: String, val host: String, val path: String, val query: String)

    /** 极简 URI 解析（不用 android.net.Uri，以便 JVM 单测）。 */
    private fun parseUri(dataString: String): ParsedUri? {
        val schemeEnd = dataString.indexOf("://")
        if (schemeEnd <= 0) return null
        val scheme = dataString.substring(0, schemeEnd)
        if (scheme.any { !it.isLetterOrDigit() && it != '+' && it != '-' && it != '.' }) return null
        val rest = dataString.substring(schemeEnd + 3)
        val queryStart = rest.indexOf('?')
        val beforeQuery = if (queryStart < 0) rest else rest.substring(0, queryStart)
        val query = if (queryStart < 0) "" else rest.substring(queryStart + 1)
        val slash = beforeQuery.indexOf('/')
        val host = if (slash < 0) beforeQuery else beforeQuery.substring(0, slash)
        if (host.isEmpty()) return null
        val path = if (slash < 0) "" else beforeQuery.substring(slash)
        return ParsedUri(scheme, host, path, query)
    }

    private fun parseQuery(rawQuery: String): Map<String, String> {
        if (rawQuery.isEmpty()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (pair in rawQuery.split("&")) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val rawKey = if (eq < 0) pair else pair.substring(0, eq)
            val rawValue = if (eq < 0) "" else pair.substring(eq + 1)
            // 键与值同口径解码（2026-11-16 N9：旧实现只解键，值里的
            // %XX／+ 原样进参数，含中文或空格的 query 值会错）。
            // `+` 先换 %2B：值里的 `+` 是字面加号，不是空格。
            val key = decodeQueryComponent(rawKey)
            val value = decodeQueryComponent(rawValue)
            map[key] = value
        }
        return map
    }

    private fun decodeQueryComponent(raw: String): String = runCatching {
        URLDecoder.decode(raw.replace("+", "%2B"), Charsets.UTF_8.name())
    }.getOrDefault(raw)
}
