// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import com.jobeen.ime.R

/**
 * 设置目录的两个生产用途（2026-12-16 核查 C2 瘦身后）：
 * - [catalogPageKeys]：深链可直达的页键集合，供 DeepLinkRouter
 *   校验深链键（敏感页另在路由出口拦截）；
 * - [catalogRows]：候选页焦点定位的行标题索引，供
 *   CandidateSettingsScreen 按组取焦点标题集。
 *
 * 导航入口本身是 ReferencePages.kt 的 HubRow（主页／设置二级／
 * 文件／工具四页显示哪些行），不在本文件重复登记：旧版目录页
 * 标题／副标题／分组与 78 行非候选静态行生产零读，已删净。
 * 加新页时：HubRow 管入口显不显示，本文件只在深链要直达时
 * 才往键集里加键。
 */

/**
 * 深链页键集合：与 SettingsRoutes 的分发键对齐，幽灵键不进表。
 * 口径（2026-12-16 核查 A3）：四页 HubRow 行键全登记（含主页
 * 「设置」行 settings_hub）；symbol_bar／app_appearance 无入口
 * 行、靠深链与页内直达（输入行为符号行／关于外观与主题），
 * 保留登记使深链可达。底栏页签与工具键（about／home／
 * settings／word_creation）走 DeepLinkRouter 别名表，不进本集。
 */
fun catalogPageKeys(): Set<String> = setOf(
    "schema", "rime", "skin", "settings_hub",
    "keyboard", "keyboard_behavior", "candidates",
    "fonts", "toolbar", "keyboardMenu", "symbol_bar",
    "files", "scheme_update", "userdict", "backup",
    "phrase", "clipboard", "ai", "voice", "stats", "app_appearance",
)

/**
 * 目录行：候选页内静态偏好行。sectionRes＝行所在分组
 * （内容组／窗口组），焦点定位按组取标题集；
 * focusTitleRes＝定位标题，缺省为行标题本身。
 */
data class CatalogRow(
    val titleRes: Int,
    val pageKey: String,
    val sectionRes: Int? = null,
    val focusTitleRes: Int? = null,
)

/**
 * 候选页焦点行：实际渲染 19 行全登记（内容组 5＋窗口组 14），
 * 顺序即渲染序；未登记行焦点定位不到，候选页加行须同步登记。
 */
fun catalogRows(): List<CatalogRow> = listOf(
    // 候选：内容组。
    CatalogRow(R.string.model_prediction_enable, "candidates", R.string.candidate_content),
    CatalogRow(R.string.model_rerank_enable, "candidates", R.string.candidate_content),
    CatalogRow(R.string.email_suffix_enable, "candidates", R.string.candidate_content),
    CatalogRow(R.string.rare_characters_enable, "candidates", R.string.candidate_content),
    CatalogRow(R.string.calculator_title, "candidates", R.string.candidate_content),
    // 候选：窗口组。
    CatalogRow(R.string.candidate_show_index, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_show_comment, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_inline_input_mode, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_border, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_line_limit, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_max_lines, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_spacing, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_scale, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_fill_mode, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_auto_shrink, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_full_display, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_inline_suggestion, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_swipe_paging, "candidates", R.string.candidate_window),
    CatalogRow(R.string.candidate_manual_paging_button, "candidates", R.string.candidate_window),
)
