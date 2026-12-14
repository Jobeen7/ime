// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import com.jobeen.ime.R

/**
 * 主设置页分组：固定顺序即主页呈现顺序。
 * 只做导航／呈现层模型：不含点击动作、不含偏好键、不碰键盘服务。
 */
enum class MainSettingGroup(val key: String) {
    /** 输入与方案：方案选择、方案更新、RIME 部署、候选与预测。 */
    INPUT("input"),

    /** 键盘：布局、皮肤、菜单、工具栏、符号栏。 */
    KEYBOARD("keyboard"),

    /** 外观：应用外观、字体、全局样式。 */
    APPEARANCE("appearance"),

    /** 文件与传输：方案文件、备份与恢复。 */
    FILES("files"),

    /** 数据管理：用户词库、常用语、剪贴板。 */
    DATA("data"),

    /** 工具与服务：AI、语音、输入统计。 */
    TOOLS("tools"),

}

// ---- 设置目录整树（通用渲染器＋搜索页用） ----
//
// 两套目录的分工（P2-12，不删 MainSettingsCatalog）：
// 导航来源是 ReferencePages.kt 的 HubRow（主页显示哪些入口）；
// 本文件是深链与焦点定位的来源——catalogPageKeys() 供 DeepLinkRouter
// 校验深链键，catalogRows() 供 CandidateSettingsScreen 取焦点标题。
// 两集合已核对一致：20 个目录键全有路由，无深链键指向不存在的页；
// 加页时两处都要对上（HubRow 管主页显不显示，本文件管深链到不到）。

/**
 * 目录页：主页入口页。标题／副标题以字符串资源记，
 * 调用方（可组合函数内）解析后供搜索与渲染用。
 * route＝可选导航目标：为空时按 key 本身导航；非空时按该值导航，
 * 值须为目录页键（今天 20 页全为空，即 key 即导航目标）。
 */
data class CatalogPage(
    val key: String,
    val titleRes: Int,
    val subtitleRes: Int?,
    val group: MainSettingGroup,
    val route: String? = null,
) {
    /** 生效的导航目标键：route 为空即 key 本身。 */
    val navKey: String get() = route ?: key
}

/**
 * 目录行：页内静态偏好行。动态标题的行（字体角色、已选词库、
 * 带版本号的更新行）不进索引：标题不稳定，搜不到也定不了位。
 * sectionRes＝行所在分段（键盘分类、候选分组等），用于结果路径；
 * focusTitleRes＝点结果后定位的标题：缺省为行标题本身；键盘行
 * 定位到所在分类行（分类页内行不在主页层，定分类行才是可达目标）。
 */
data class CatalogRow(
    val titleRes: Int,
    val pageKey: String,
    val sectionRes: Int? = null,
    val focusTitleRes: Int? = null,
)

/** 入口页：与主页行一一对应，键与主页行键一致。 */
fun catalogPages(): List<CatalogPage> = listOf(
    // 主页：输入方案／RIME 部署／键盘皮肤＋设置选项合并（2026-12-14）。
    CatalogPage("schema", R.string.schema_settings, R.string.row_sub_schema_settings, MainSettingGroup.INPUT),
    CatalogPage("rime", R.string.rime_title, R.string.row_sub_rime, MainSettingGroup.INPUT),
    CatalogPage("skin", R.string.keyboard_theme, R.string.row_sub_skin, MainSettingGroup.APPEARANCE),
    CatalogPage("keyboard", R.string.keyboard_settings, R.string.row_sub_keyboard, MainSettingGroup.KEYBOARD),
    CatalogPage("keyboard_behavior", R.string.kb_cat_behavior, R.string.kb_cat_behavior_desc, MainSettingGroup.KEYBOARD),
    CatalogPage("candidates", R.string.prediction_candidates, R.string.row_sub_candidates, MainSettingGroup.KEYBOARD),
    CatalogPage("fonts", R.string.fonts_title, null, MainSettingGroup.APPEARANCE),
    CatalogPage("toolbar", R.string.toolbar_title, R.string.toolbar_settings_desc, MainSettingGroup.KEYBOARD),
    CatalogPage("keyboardMenu", R.string.keyboard_menu_title, R.string.row_sub_keyboard_menu, MainSettingGroup.KEYBOARD),
    CatalogPage("symbol_bar", R.string.symbol_bar_title, R.string.row_sub_symbol_bar, MainSettingGroup.KEYBOARD),
    // 文件。
    CatalogPage("files", R.string.schema_files, R.string.row_sub_files, MainSettingGroup.FILES),
    CatalogPage("scheme_update", R.string.schema_update_title, R.string.row_sub_scheme_update, MainSettingGroup.INPUT),
    CatalogPage("userdict", R.string.user_dict, R.string.row_sub_userdict, MainSettingGroup.DATA),
    CatalogPage("backup", R.string.backup_restore, R.string.row_sub_backup, MainSettingGroup.FILES),
    // 工具。
    CatalogPage("phrase", R.string.phrase_title, R.string.row_sub_phrase, MainSettingGroup.DATA),
    CatalogPage("clipboard", R.string.clipboard_manager, R.string.row_sub_clipboard, MainSettingGroup.DATA),
    CatalogPage("ai", R.string.ai_title, R.string.row_sub_ai, MainSettingGroup.TOOLS),
    CatalogPage("voice", R.string.voice_settings, R.string.row_sub_voice, MainSettingGroup.TOOLS),
    CatalogPage("stats", R.string.input_stats_title, R.string.row_sub_stats, MainSettingGroup.TOOLS),
    // 关于（底栏直达，不在主页行里）。
    CatalogPage("app_appearance", R.string.appearance_title, R.string.app_appearance, MainSettingGroup.APPEARANCE),
)

/** 目录页键集合：深链路由与导航分发共用此单一来源，不另手写键表。 */
fun catalogPageKeys(): Set<String> = catalogPages().map { it.key }.toSet()

/** 页内静态行：仅含行标题稳定的行；方案管理、皮肤、统计、方案文件页只出页结果。 */
fun catalogRows(): List<CatalogRow> = listOf(
    // 键盘：按分类；定位目标＝分类行。
    CatalogRow(R.string.key_sound, "keyboard", R.string.kb_cat_sound, R.string.kb_cat_sound),
    CatalogRow(R.string.key_sound_volume, "keyboard", R.string.kb_cat_sound, R.string.kb_cat_sound),
    CatalogRow(R.string.key_custom_sound, "keyboard", R.string.kb_cat_sound, R.string.kb_cat_sound),
    CatalogRow(R.string.key_custom_sound_pick, "keyboard", R.string.kb_cat_sound, R.string.kb_cat_sound),
    CatalogRow(R.string.key_custom_sound_clear, "keyboard", R.string.kb_cat_sound, R.string.kb_cat_sound),
    CatalogRow(R.string.key_sound_preview, "keyboard", R.string.kb_cat_sound, R.string.kb_cat_sound),
    CatalogRow(R.string.key_vibration, "keyboard", R.string.kb_cat_haptics, R.string.kb_cat_haptics),
    CatalogRow(R.string.key_vibration_follow_system, "keyboard", R.string.kb_cat_haptics, R.string.kb_cat_haptics),
    CatalogRow(R.string.key_vibration_amplitude, "keyboard", R.string.kb_cat_haptics, R.string.kb_cat_haptics),
    CatalogRow(R.string.key_vibration_duration, "keyboard", R.string.kb_cat_haptics, R.string.kb_cat_haptics),
    CatalogRow(R.string.key_release_vibration, "keyboard", R.string.kb_cat_haptics, R.string.kb_cat_haptics),
    CatalogRow(R.string.swipe_trigger_distance, "keyboard", R.string.kb_cat_gesture, R.string.kb_cat_gesture),
    CatalogRow(R.string.gesture_swipe_velocity, "keyboard", R.string.kb_cat_gesture, R.string.kb_cat_gesture),
    CatalogRow(R.string.gesture_long_press_timeout, "keyboard", R.string.kb_cat_gesture, R.string.kb_cat_gesture),
    CatalogRow(R.string.gesture_repeat_interval, "keyboard", R.string.kb_cat_gesture, R.string.kb_cat_gesture),
    CatalogRow(R.string.gesture_double_tap_timeout, "keyboard", R.string.kb_cat_gesture, R.string.kb_cat_gesture),
    CatalogRow(R.string.gesture_slide_step, "keyboard", R.string.kb_cat_gesture, R.string.kb_cat_gesture),
    CatalogRow(R.string.mnemonic_hints, "keyboard", R.string.kb_cat_display, R.string.kb_cat_display),
    CatalogRow(R.string.decoration_effects, "keyboard", R.string.kb_cat_display, R.string.kb_cat_display),
    CatalogRow(R.string.key_ripple_effect, "keyboard", R.string.kb_cat_display, R.string.kb_cat_display),
    CatalogRow(R.string.key_border_show, "keyboard", R.string.kb_cat_display, R.string.kb_cat_display),
    CatalogRow(R.string.expand_border, "keyboard", R.string.kb_cat_display, R.string.kb_cat_display),
    CatalogRow(R.string.display_hide_symbol, "keyboard", R.string.kb_cat_display, R.string.kb_cat_display),
    CatalogRow(R.string.display_hide_hint, "keyboard", R.string.kb_cat_display, R.string.kb_cat_display),
    CatalogRow(R.string.key_corner_radius, "keyboard", R.string.kb_cat_display, R.string.kb_cat_display),
    CatalogRow(R.string.key_x_gap, "keyboard", R.string.keyboard_layout, R.string.keyboard_layout),
    CatalogRow(R.string.key_y_gap, "keyboard", R.string.keyboard_layout, R.string.keyboard_layout),
    CatalogRow(R.string.keyboard_height, "keyboard", R.string.keyboard_layout, R.string.keyboard_layout),
    CatalogRow(R.string.keyboard_height_landscape, "keyboard", R.string.keyboard_layout, R.string.keyboard_layout),
    CatalogRow(R.string.horizontal_padding, "keyboard", R.string.keyboard_layout, R.string.keyboard_layout),
    CatalogRow(R.string.bottom_padding, "keyboard", R.string.keyboard_layout, R.string.keyboard_layout),
    CatalogRow(R.string.ignore_system_insets, "keyboard", R.string.keyboard_layout, R.string.keyboard_layout),
    CatalogRow(R.string.symbol_pairing, "keyboard", R.string.kb_cat_behavior, R.string.kb_cat_behavior),
    // 候选：内容组／窗口组。
    CatalogRow(R.string.model_prediction_enable, "candidates", R.string.candidate_content),
    CatalogRow(R.string.model_rerank_enable, "candidates", R.string.candidate_content),
    CatalogRow(R.string.rare_characters_enable, "candidates", R.string.candidate_content),
    CatalogRow(R.string.candidate_show_index, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_show_comment, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_border, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_line_limit, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_max_lines, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_auto_shrink, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_full_display, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_inline_suggestion, "candidates", R.string.candidate_window),
    // 剪切板：监听／历史／规则。
    CatalogRow(R.string.clipboard_listening, "clipboard", R.string.clipboard_listening),
    CatalogRow(R.string.clipboard_max_entries, "clipboard", R.string.clipboard_history),
    CatalogRow(R.string.clipboard_retention_days, "clipboard", R.string.clipboard_history),
    CatalogRow(R.string.clipboard_dedup, "clipboard", R.string.clipboard_rules),
    CatalogRow(R.string.clipboard_return_after_paste, "clipboard", R.string.clipboard_rules),
    // 语音：模型组／插件组。
    // U-M3：定位标题须是页内真实渲染的行标题——“识别模型”在语音页
    // 不存在（模型行标题是“本地语音模型”），旧值永不到达、3 秒超时后
    // 静默放弃；改指定真实行标题，搜索结果标题本身仍为“识别模型”。
    CatalogRow(
        R.string.voice_recognition_model, "voice", R.string.voice_model_group,
        R.string.voice_local_model,
    ),
    CatalogRow(R.string.cloud_voice_plugins, "voice", R.string.cloud_voice_plugins),
    // 词库：造词／手动备份／定期同步／高级。
    CatalogRow(R.string.word_creation_title, "userdict", R.string.word_creation_title),
    CatalogRow(R.string.user_dict_export, "userdict", R.string.user_dict_manual_backup),
    CatalogRow(R.string.user_dict_import, "userdict", R.string.user_dict_manual_backup),
    CatalogRow(R.string.user_dict_periodic_sync, "userdict", R.string.user_dict_periodic_sync),
    CatalogRow(R.string.user_dict_periodic_interval, "userdict", R.string.user_dict_periodic_sync),
    CatalogRow(R.string.user_dict_allow_http, "userdict", R.string.user_dict_advanced),
    CatalogRow(R.string.user_dict_upload, "userdict", R.string.user_dict_advanced),
    CatalogRow(R.string.user_dict_download, "userdict", R.string.user_dict_advanced),
    CatalogRow(R.string.user_dict_upload_schemes, "userdict", R.string.user_dict_advanced),
    CatalogRow(R.string.user_dict_download_schemes, "userdict", R.string.user_dict_advanced),
    CatalogRow(R.string.user_dict_deleted_words, "userdict", R.string.user_dict_advanced),
    // 关于：无分段。
    // 外观：应用外观。
    CatalogRow(R.string.app_appearance, "app_appearance", R.string.app_appearance),
    // 方案更新：语法模型＋本地信息（远程信息行须先联网检查才出现，不进索引）。
    CatalogRow(R.string.schema_model_grammar, "scheme_update", R.string.schema_model_grammar),
    CatalogRow(R.string.schema_update_current_schema, "scheme_update", R.string.schema_update_local_info),
    CatalogRow(R.string.schema_update_local_schema, "scheme_update", R.string.schema_update_local_info),
    CatalogRow(R.string.schema_update_local_dict, "scheme_update", R.string.schema_update_local_info),
    CatalogRow(R.string.schema_update_local_gram, "scheme_update", R.string.schema_update_local_info),
    // RIME：部署／同步／重置／通知／同步文件夹／远程路径／清理残留。
    CatalogRow(R.string.rime_deploy, "rime"),
    CatalogRow(R.string.rime_sync, "rime"),
    CatalogRow(R.string.rime_reset, "rime"),
    CatalogRow(R.string.rime_notice, "rime"),
    CatalogRow(R.string.rime_sync_folder, "rime"),
    CatalogRow(R.string.rime_sync_folder_path, "rime"),
    CatalogRow(R.string.rime_sync_cleanup_orphans, "rime"),
    // 键盘菜单：列表行全动态（顺序／增删由用户定），只索引稳定的恢复默认。
    CatalogRow(R.string.reset_default, "keyboardMenu"),
    // 工具栏：主页稳定行；首行标题是当前工具栏名（动态），不进索引。
    CatalogRow(R.string.toolbar_edit_buttons, "toolbar", R.string.toolbar_current),
    CatalogRow(R.string.toolbar_hide_toolbar, "toolbar", R.string.toolbar_current),
    CatalogRow(R.string.toolbar_custom_toolbars, "toolbar", R.string.toolbar_custom_toolbars),
    CatalogRow(R.string.toolbar_new_toolbar, "toolbar", R.string.toolbar_custom_toolbars),
    // 符号栏：符号列表全动态，只索引新增行的保存按钮。
    CatalogRow(R.string.symbol_bar_save, "symbol_bar"),
    // 常用语：两开关＋新建；常用语列表行全动态，不进索引。
    CatalogRow(R.string.phrase_shortcut_title, "phrase"),
    CatalogRow(R.string.phrase_auto_sort_title, "phrase"),
    CatalogRow(R.string.phrase_add, "phrase"),
    // AI：服务商＋指令＋军师记忆三组标题行（锚点见 AiSettingsScreen）。
    CatalogRow(R.string.ai_providers, "ai"),
    CatalogRow(R.string.ai_instructions, "ai"),
    CatalogRow(R.string.ai_memory, "ai"),
    // 备份：创建／还原两按钮。
    CatalogRow(R.string.backup_create, "backup"),
    CatalogRow(R.string.backup_restore_from_file, "backup"),
)

// ---- 折叠分组默认展开态（S11） ----

/** 折叠分组组键：与各设置页 SettingsGroup 的默认展开态一一对应。 */
const val GROUP_CANDIDATE_CONTENT = "candidate_content"
const val GROUP_CANDIDATE_WINDOW = "candidate_window"
const val GROUP_AI_PROVIDERS = "ai_providers"
const val GROUP_AI_INSTRUCTIONS = "ai_instructions"
const val GROUP_AI_MEMORY = "ai_memory"

/**
 * 分组默认展开态：纯函数，组键 → 是否默认展开。
 * 折叠已取消（2026-11-30 他令）：全部组默认展开。
 * 调用方把结果传给 SettingsGroup 的 defaultExpanded 参数；
 * 改默认值只改这里。
 */
fun defaultExpanded(groupKey: String): Boolean = true

