// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import com.jobeen.ime.R

/**
 * 设置目录整树（v3）：只做导航层模型——目录页键、标题、副标题。
 * 不含点击动作、不含偏好键、不碰键盘服务。
 *
 * v3 已删（G3 搜索整个不要、G2 分组子页机制删除）：
 * MainSettingGroup／MainSettingEntry／groupMainSettings／
 * directPageForGroup、CatalogRow／catalogRows()、ResolvedPage／
 * ResolvedRow／SearchResult、buildSearchPath／fuzzyContains／
 * searchCatalog、FOCUS_CONSUMING_PAGE_KEYS、PendingFocus 消费端。
 * 行定位（PendingFocus／rowAnchor）随搜索一起删除。
 * 唯一残留引用在别组文件：
 * CandidateSettingsScreen.kt 的 catalogRows() 两处调用。
 */

/**
 * 目录页：主页入口页。标题／副标题以字符串资源记，
 * 调用方（可组合函数内）解析后供渲染用。
 * route＝可选导航目标：为空时按 key 本身导航；非空时按该值导航，
 * 值须为目录页键（今天 22 页全为空，即 key 即导航目标）。
 */
data class CatalogPage(
    val key: String,
    val titleRes: Int,
    val subtitleRes: Int?,
    val route: String? = null,
) {
    /** 生效的导航目标键：route 为空即 key 本身。 */
    val navKey: String get() = route ?: key
}

/** 入口页：与主页行一一对应，键与主页行键一致。 */
fun catalogPages(): List<CatalogPage> = listOf(
    CatalogPage("schema", R.string.schema_settings, R.string.row_sub_schema_settings),
    CatalogPage("rime", R.string.rime_title, R.string.row_sub_rime),
    CatalogPage("candidates", R.string.prediction_candidates, null),
    CatalogPage("skin", R.string.keyboard_theme, R.string.row_sub_skin),
    CatalogPage("keyboard", R.string.keyboard_settings, R.string.row_sub_keyboard),
    CatalogPage("keyboardMenu", R.string.keyboard_menu_title, null),
    CatalogPage("toolbar", R.string.toolbar_title, null),
    CatalogPage("appearance", R.string.appearance_title, R.string.row_sub_appearance),
    CatalogPage("clipboard", R.string.clipboard_manager, R.string.row_sub_clipboard),
    CatalogPage("phrase", R.string.phrase_title, R.string.row_sub_phrase),
    CatalogPage("ai", R.string.ai_title, R.string.row_sub_ai),
    CatalogPage("voice", R.string.voice_settings, R.string.row_sub_voice),
    CatalogPage("stats", R.string.input_stats_title, R.string.row_sub_stats),
    CatalogPage("userdict", R.string.user_dict, null),
    CatalogPage("backup", R.string.backup_restore, null),
    CatalogPage("files", R.string.schema_files, R.string.row_sub_files),
    CatalogPage("about", R.string.about_us, R.string.row_sub_about),
    // v5 hub／工具 tab 新增（副标题全 null，符号栏行副标题见 strings，
    // 脚本行副标题是语音页同款“JS语音插件”）。
    CatalogPage("font", R.string.keyboard_font_title, null),
    CatalogPage("sound", R.string.sound_haptics_title, null),
    CatalogPage("network", R.string.network_storage_title, null),
    CatalogPage("symbolBar", R.string.symbol_bar_settings_title, null),
    CatalogPage("script", R.string.script_title, R.string.voice_js_plugins),
)

/** 目录页键集合：深链路由与导航分发共用此单一来源，不另手写键表。 */
fun catalogPageKeys(): Set<String> = catalogPages().map { it.key }.toSet()

// ---- 折叠分组默认展开态（S11） ----

/** 折叠分组组键：与各设置页 SettingsGroup 的默认展开态一一对应。 */
const val GROUP_CANDIDATE_CONTENT = "candidate_content"
const val GROUP_CANDIDATE_WINDOW = "candidate_window"
const val GROUP_AI_PROVIDERS = "ai_providers"
const val GROUP_AI_INSTRUCTIONS = "ai_instructions"

/**
 * 分组默认展开态：纯函数，组键 → 是否默认展开。
 * 折叠已取消（2026-11-30 他令）：全部组默认展开。
 * 调用方把结果传给 SettingsGroup 的 defaultExpanded 参数；
 * 改默认值只改这里。
 */
fun defaultExpanded(groupKey: String): Boolean = true
