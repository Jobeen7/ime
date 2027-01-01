// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import com.jobeen.ime.ui.screen.PendingFocus
import com.jobeen.ime.ui.screen.SymbolBarKind

/**
 * 设置页键 → 目标页的唯一分发点。
 *
 * 四个页签（主页/文件/工具/关于）以及旧深链都走这里，
 * 之前各页各自发 `jime://` 深链、再由 MainActivity 解析，结果
 * 除个别键外全部落回 MainActivity 本身（点了没反应/跳错页）。
 *
 * 栈口径统一（2026-12-16 核查 A2）：所有目标页一律
 * CLEAR_TOP+SINGLE_TOP——栈内已有同页时清掉其上页面并复用
 * 该实例（新 Intent 经 ImeActivity.onNewIntent 更新 extra），
 * 不叠同页多实例；关于页与其它页同口径，不再单独带 flags。
 */
object SettingsRoutes {

    /**
     * 打开 [pageKey] 对应的设置页；未知键只记日志。
     * [params] 为深链 query 参数透传（应用内点按传空）：目前
     * symbol_bar 用 action=numericSymbols/t9Symbols 定种类，
     * 其余参数不丢弃语义、由目标页键本身决定落点。
     */
    fun open(
        context: Context,
        pageKey: String,
        params: Map<String, String> = emptyMap(),
    ) {
        // 搜索定位请求只属于目标页：去别的页先清残留，防下一页误滚。
        PendingFocus.clearIfNotTarget(pageKey)
        openPage(context, pageKey, params)
        // 系统默认转场会把新旧窗口一起平移，两页同屏重影
        // （2026-12-16 真机视频）；与页签转场同口径置零。
        val activity = context as? android.app.Activity
        if (activity != null) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                activity.overrideActivityTransition(
                    android.app.Activity.OVERRIDE_TRANSITION_OPEN, 0, 0,
                )
            } else {
                @Suppress("DEPRECATION")
                activity.overridePendingTransition(0, 0)
            }
        }
    }

    /** 统一栈口径起页：复用栈内已有实例并清掉其上页面。 */
    private fun start(context: Context, intent: Intent) {
        context.startActivity(
            intent.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            ),
        )
    }

    private fun openPage(
        context: Context,
        pageKey: String,
        params: Map<String, String>,
    ) {
        when (pageKey) {
            // settings 与 settings_hub 同目标：主页设置卡
            // （键盘菜单「设置」、深链 settings 同落点；设置签已删）。
            "settings_hub" -> start(context, Intent(context, MainActivity::class.java))
            "settings" -> start(context, Intent(context, MainActivity::class.java))
            // 主页顶栏键盘钮：启用引导（试打/启用现有入口）。
            "setup_guide" -> start(context, Intent(context, SetupActivity::class.java))
            "schema" -> start(context, Intent(context, SchemaSettingsActivity::class.java))
            "scheme_update" -> start(context, Intent(context, SchemeUpdateActivity::class.java))
            "rime" -> start(context, Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_RIME, true))
            "candidates" -> start(context, Intent(context, PredictionSettingsActivity::class.java))
            "keyboard" -> start(context, Intent(context, KeyboardSettingsActivity::class.java))
            "keyboard_behavior" -> start(
                context,
                Intent(context, KeyboardSettingsActivity::class.java)
                    .putExtra(KeyboardSettingsActivity.EXTRA_CATEGORY, "BEHAVIOR"),
            )
            "keyboard_sound" -> start(
                context,
                Intent(context, KeyboardSettingsActivity::class.java)
                    .putExtra(KeyboardSettingsActivity.EXTRA_CATEGORY, "SOUND"),
            )
            "skin" -> start(context, Intent(context, KeyboardThemeActivity::class.java))
            "keyboardMenu" -> start(context, Intent(context, KeyboardMenuSettingsActivity::class.java))
            "toolbar" -> start(context, Intent(context, ToolbarActivity::class.java))
            // 符号页种类显式传，不靠 Activity 默认：深链
            // action=numericSymbols 落数字键盘符号，其余（t9Symbols
            // 与无参 symbol_bar）落中文九键符号。
            "symbol_bar" -> start(
                context,
                Intent(context, SymbolBarSettingsActivity::class.java)
                    .putExtra(
                        SymbolBarSettingsActivity.EXTRA_KIND,
                        if (params["action"] == "numericSymbols") {
                            SymbolBarKind.NUMBER.name
                        } else {
                            SymbolBarKind.T9.name
                        },
                    ),
            )
            "fonts" -> start(
                context,
                Intent(context, AppearanceActivity::class.java)
                    .putExtra("appearance_category", "fonts"),
            )
            "app_appearance" -> start(
                context,
                Intent(context, AppearanceActivity::class.java)
                    .putExtra("appearance_category", "app"),
            )
            "clipboard" -> start(context, Intent(context, ClipboardActivity::class.java))
            "phrase" -> start(context, Intent(context, PhraseActivity::class.java))
            "ai" -> start(context, Intent(context, AiActivity::class.java))
            "voice" -> start(context, Intent(context, VoiceSettingsActivity::class.java))
            "stats" -> start(context, Intent(context, InputStatsActivity::class.java))
            // AI 页含授权 Key，不进深链键集（catalogPageKeys 无此键），只走应用内点按。
            "mcp" -> start(context, Intent(context, McpActivity::class.java))
            "userdict" -> start(context, Intent(context, UserDictActivity::class.java))
            "backup" -> start(context, Intent(context, BackupActivity::class.java))
            "files" -> openAppFiles(context)
            // 关于是底栏页签，与其它页同走统一栈口径。
            "about" -> start(context, Intent(context, AboutActivity::class.java))
            // home 即主页 MainActivity（singleTask，复用栈内主页）。
            "home" -> start(context, Intent(context, MainActivity::class.java))
            "word_creation" -> start(context, Intent(context, WordCreationActivity::class.java))
            "backup_export" -> start(
                context,
                Intent(context, BackupActivity::class.java)
                    .putExtra(BackupActivity.EXTRA_MODE, BackupActivity.MODE_BACKUP),
            )
            "backup_import" -> start(
                context,
                Intent(context, BackupActivity::class.java)
                    .putExtra(BackupActivity.EXTRA_MODE, BackupActivity.MODE_RESTORE),
            )
            else -> android.util.Log.w("SettingsRoutes", "未知设置页键：$pageKey，已忽略")
        }
    }

    /**
     * 应用文件：优先交给系统文件浏览器读 DocumentsProvider；
     * 本机（One UI）没有 DocumentsUI，硬起会弹「选择应用」的选择器，
     * 这种情况下直接落到应用内文件列表页，保证点了就到。
     */
    private fun openAppFiles(context: Context) {
        val rootUri = DocumentsContract.buildRootUri(
            AppFilesDocumentsProvider.AUTHORITY,
            AppFilesDocumentsProvider.ROOT_ID,
        )
        val documentsUi = Intent(Intent.ACTION_VIEW, rootUri)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .setPackage("com.android.documentsui")
        val resolvable = runCatching {
            context.packageManager.resolveActivity(documentsUi, 0) != null
        }.getOrDefault(false)
        if (resolvable) {
            context.startActivity(documentsUi)
        } else {
            start(context, Intent(context, FileBrowserActivity::class.java))
        }
    }
}
