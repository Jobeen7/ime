// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract

/**
 * 设置页键 → 目标页的唯一分发点。
 *
 * 四个页签（主页/文件/工具/关于）以及旧深链都走这里，
 * 之前各页各自发 `jime://` 深链、再由 MainActivity 解析，结果
 * 除个别键外全部落回 MainActivity 本身（点了没反应/跳错页）。
 */
object SettingsRoutes {

    /** 打开 [pageKey] 对应的设置页；未知键只记日志。 */
    fun open(context: Context, pageKey: String) {
        openPage(context, pageKey)
        // 系统默认转场会把新旧窗口一起平移，两页同屏重影
        // （2026-12-16 真机视频）；与页签转场同口径置零。
        @Suppress("DEPRECATION")
        (context as? android.app.Activity)?.overridePendingTransition(0, 0)
    }

    private fun openPage(context: Context, pageKey: String) {
        when (pageKey) {
            "settings_hub" -> context.startActivity(Intent(context, SettingsHubActivity::class.java))
            "schema" -> context.startActivity(Intent(context, SchemaSettingsActivity::class.java))
            "scheme_update" -> context.startActivity(Intent(context, SchemeUpdateActivity::class.java))
            "rime" -> context.startActivity(Intent(context, RimeActivity::class.java))
            "candidates" -> context.startActivity(Intent(context, PredictionSettingsActivity::class.java))
            "keyboard" -> context.startActivity(Intent(context, KeyboardSettingsActivity::class.java))
            "keyboard_behavior" -> context.startActivity(
                Intent(context, KeyboardSettingsActivity::class.java)
                    .putExtra(KeyboardSettingsActivity.EXTRA_CATEGORY, "BEHAVIOR"),
            )
            "keyboard_sound" -> context.startActivity(
                Intent(context, KeyboardSettingsActivity::class.java)
                    .putExtra(KeyboardSettingsActivity.EXTRA_CATEGORY, "SOUND"),
            )
            "skin" -> context.startActivity(Intent(context, KeyboardThemeActivity::class.java))
            "keyboardMenu" -> context.startActivity(Intent(context, KeyboardMenuSettingsActivity::class.java))
            "toolbar" -> context.startActivity(Intent(context, ToolbarActivity::class.java))
            "symbol_bar" -> context.startActivity(Intent(context, SymbolBarSettingsActivity::class.java))
            "fonts" -> context.startActivity(
                Intent(context, AppearanceActivity::class.java)
                    .putExtra("appearance_category", "fonts"),
            )
            "app_appearance" -> context.startActivity(
                Intent(context, AppearanceActivity::class.java)
                    .putExtra("appearance_category", "app"),
            )
            "clipboard" -> context.startActivity(Intent(context, ClipboardActivity::class.java))
            "phrase" -> context.startActivity(Intent(context, PhraseActivity::class.java))
            "ai" -> context.startActivity(Intent(context, AiActivity::class.java))
            "voice" -> context.startActivity(Intent(context, VoiceSettingsActivity::class.java))
            "stats" -> context.startActivity(Intent(context, InputStatsActivity::class.java))
            "userdict" -> context.startActivity(Intent(context, UserDictActivity::class.java))
            "backup" -> context.startActivity(Intent(context, BackupActivity::class.java))
            "files" -> openAppFiles(context)
            // 关于是底栏页签：复用栈内已有实例，不叠新页（核查 A3）。
            "about" -> context.startActivity(
                Intent(context, AboutActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
                ),
            )
            // home 即 MainActivity 本身（2026-12-08 起 MainActivity 就是主页）。
            "home" -> context.startActivity(Intent(context, MainActivity::class.java))
            // settings 深链落设置二级页（主页「设置」行同目标）；
            // 旧空操作在已在主页时点了无反应（2026-12-16 核查 A5）。
            "settings" -> context.startActivity(Intent(context, SettingsHubActivity::class.java))
            "word_creation" -> context.startActivity(Intent(context, WordCreationActivity::class.java))
            "backup_export" -> context.startActivity(
                Intent(context, BackupActivity::class.java)
                    .putExtra(BackupActivity.EXTRA_MODE, BackupActivity.MODE_BACKUP),
            )
            "backup_import" -> context.startActivity(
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
            context.startActivity(Intent(context, FileBrowserActivity::class.java))
        }
    }
}
