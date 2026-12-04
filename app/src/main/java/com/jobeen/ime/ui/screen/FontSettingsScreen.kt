// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import android.content.Context
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.R
import com.jobeen.ime.data.keyboard.theme.FontChoice
import com.jobeen.ime.data.keyboard.theme.FontRole
import com.jobeen.ime.data.keyboard.theme.GlobalFonts
import com.jobeen.ime.ui.screen.ScreenComponent.SettingsGroup
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 键盘字体页（v5 屏 4）：一页三段——字体文件／键盘字体／设置。
 * 字体导入／管理／删除／选择逻辑原文自 AppearanceScreen.kt 的 FONTS 分类搬入，
 * 行为不变；字体选择器由对话框改成底部 sheet（v5 屏 5）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FontSettingsScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var fontChoices by remember {
        mutableStateOf(FontRole.entries.associateWith { GlobalFonts.getChoice(context, it) })
    }
    var fontTarget by remember { mutableStateOf<FontRole?>(null) }
    var fontImportError by remember { mutableStateOf(false) }
    // 字体文件列表：进页时取一次（不在组合中逐帧做文件 IO），导入／删除后刷新。
    var importedFonts by remember { mutableStateOf<List<GlobalFonts.ImportedFont>>(emptyList()) }
    var fontDeleteTarget by remember { mutableStateOf<GlobalFonts.ImportedFont?>(null) }
    var pendingFontRole by remember { mutableStateOf<FontRole?>(null) }
    var fontEnabled by remember { mutableStateOf(isFontEnabled(context)) }
    val sheetState = rememberModalBottomSheetState()

    LaunchedEffect(Unit) {
        importedFonts = GlobalFonts.listImported(context)
    }

    // 导入字体（原文搬入，改动一处：无待选角色时只导入＋刷新列表，不指派给任何角色——
    // 字体文件段右上的“导入字体文件”药丸走这条路；选择 sheet 的“已导入字体文件”
    // 仍带角色进来，导入后指派给该角色，与旧对话框行为一致）。
    val fontPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val role = pendingFontRole
        pendingFontRole = null
        if (uri == null) return@rememberLauncherForActivityResult
        fontImportError = false
        val imported = runCatching {
            val input = context.contentResolver.openInputStream(uri) ?: return@runCatching null
            input.use { stream ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0L
                var overflow = false
                while (true) {
                    val n = stream.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > GlobalFonts.MAX_IMPORT_BYTES) {
                        overflow = true
                        break
                    }
                    out.write(buf, 0, n)
                }
                if (overflow) return@runCatching null
                val bytes = out.toByteArray()
                val mime = context.contentResolver.getType(uri)
                val ext = when (mime) {
                    "font/ttf", "application/x-font-ttf" -> "ttf"
                    "font/otf", "application/x-font-opentype" -> "otf"
                    else -> uri.lastPathSegment
                        ?.substringAfterLast('.', "")
                        ?.lowercase()
                        .orEmpty()
                }
                GlobalFonts.importFont(context, bytes, ext)
            }
        }.getOrNull()
        when (imported) {
            is GlobalFonts.ImportResult.Ok -> {
                if (role != null) {
                    GlobalFonts.setChoice(context, role, FontChoice.Imported(imported.fileId))
                    fontChoices = FontRole.entries.associateWith { GlobalFonts.getChoice(context, it) }
                }
                importedFonts = GlobalFonts.listImported(context)
            }
            else -> fontImportError = true
        }
    }

    SettingsPageScaffold(
        title = stringResource(R.string.keyboard_font_title),
        onBack = onBack,
    ) {
        // ---- 字体文件段：文件列表（空时居中“暂无数据”）＋右上“导入字体文件”蓝药丸 ----
        SettingsGroup(title = stringResource(R.string.font_files_title)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Button(
                    onClick = { fontPicker.launch(arrayOf("*/*")) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.import_font_file),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            if (fontImportError) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.font_import_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (importedFonts.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    // strings.xml 冻结，复用现成的“暂无数据”串。
                    Text(
                        text = stringResource(R.string.stats_no_data),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                for (font in importedFonts) {
                    val usedByLabels = mutableListOf<String>()
                    for (role in font.usedBy) usedByLabels.add(fontRoleLabel(role))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                // 标题显示导入时间（可读信息），不显示内容寻址的内部 id。
                                text = stringResource(
                                    R.string.ui_appearance_font_imported_time,
                                    importedFontTime(font.lastModifiedMs),
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = Formatter.formatFileSize(context, font.sizeBytes) +
                                    " · " + if (usedByLabels.isEmpty()) {
                                        stringResource(R.string.font_manage_unused)
                                    } else {
                                        stringResource(
                                            R.string.font_manage_used_by,
                                            usedByLabels.joinToString("、"),
                                        )
                                    },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { fontDeleteTarget = font }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.font_delete),
                            )
                        }
                    }
                }
            }
        }
        // ---- 键盘字体段：8 个部位各选字体，值右对齐 ----
        SettingsGroup(title = stringResource(R.string.keyboard_font_title)) {
            for ((index, role) in FontRole.entries.withIndex()) {
                FontRoleRow(
                    title = fontRoleLabel(role),
                    value = fontChoiceLabel(fontChoices[role]),
                    onClick = { fontTarget = role },
                    showDivider = index < FontRole.entries.lastIndex,
                )
            }
        }
        // ---- 设置段：只有一行“启用键盘字体”开关 ----
        SettingsGroup(title = stringResource(R.string.main_settings_header)) {
            ScreenComponent.SwitchRow(
                title = stringResource(R.string.enable_keyboard_font),
                checked = fontEnabled,
                onCheckedChange = { checked ->
                    setFontEnabled(context, checked)
                    fontEnabled = checked
                },
                showDivider = false,
            )
        }
    }

    // 删除确认（原文搬入）：删除后 purge 由 GlobalFonts.deleteImported 一次完成
    // （删文件＋清引用＋版本＋1＋清缓存）。
    val deleteTarget = fontDeleteTarget
    if (deleteTarget != null) {
        val usedByLabels = mutableListOf<String>()
        for (role in deleteTarget.usedBy) usedByLabels.add(fontRoleLabel(role))
        SettingsConfirmDialog(
            onDismissRequest = { fontDeleteTarget = null },
            title = stringResource(
                R.string.ui_appearance_font_imported_time,
                importedFontTime(deleteTarget.lastModifiedMs),
            ),
            text = stringResource(R.string.font_delete_confirm, deleteTarget.fileId) +
                if (usedByLabels.isEmpty()) {
                    ""
                } else {
                    "\n" + stringResource(
                        R.string.font_delete_used_by,
                        usedByLabels.joinToString("、"),
                    )
                },
            confirmText = stringResource(R.string.font_delete),
            onConfirm = {
                GlobalFonts.deleteImported(context, deleteTarget.fileId)
                importedFonts = GlobalFonts.listImported(context)
                fontChoices = FontRole.entries.associateWith { GlobalFonts.getChoice(context, it) }
                fontDeleteTarget = null
            },
            dismissText = stringResource(R.string.cancel),
            confirmColor = MaterialTheme.colorScheme.error,
        )
    }

    // 字体选择器（v5 屏 5）：由对话框改成底部 sheet；选项与取值与旧对话框一字不差
    // （跟随／系统 Sans／系统 Serif／系统 Mono／已导入字体文件；第 5 项仍是
    // 导入新文件并指派给该部位，不是从已导入文件里挑——旧行为照搬）。
    val role = fontTarget
    if (role != null) {
        val fontLabels = listOf(
            stringResource(R.string.font_follow),
            stringResource(R.string.font_sans),
            stringResource(R.string.font_serif),
            stringResource(R.string.font_mono),
            stringResource(R.string.font_imported),
        )
        val choice = fontChoices[role] ?: FontChoice.Follow
        val selected = when (choice) {
            FontChoice.Follow -> 0
            is FontChoice.System -> when (choice.family) {
                "sans-serif" -> 1
                "serif" -> 2
                "monospace" -> 3
                else -> 0
            }
            is FontChoice.Imported -> 4
        }
        ModalBottomSheet(
            onDismissRequest = { fontTarget = null },
            sheetState = sheetState,
            // 玻璃：容器色透明，内容走 GlassSheetContent（教程 Glass Bottom
            // Sheet 原值，见 ScreenComponent.kt）；scrim 不动。
            containerColor = Color.Transparent,
        ) {
            GlassSheetContent {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                Text(
                    text = fontRoleLabel(role),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                fontLabels.forEachIndexed { index, label ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                fontTarget = null
                                when (index) {
                                    0 -> GlobalFonts.setChoice(context, role, FontChoice.Follow)
                                    1 -> GlobalFonts.setChoice(
                                        context, role, FontChoice.System("sans-serif"),
                                    )
                                    2 -> GlobalFonts.setChoice(
                                        context, role, FontChoice.System("serif"),
                                    )
                                    3 -> GlobalFonts.setChoice(
                                        context, role, FontChoice.System("monospace"),
                                    )
                                    4 -> {
                                        pendingFontRole = role
                                        fontPicker.launch(arrayOf("*/*"))
                                    }
                                }
                                fontChoices = FontRole.entries.associateWith {
                                    GlobalFonts.getChoice(context, it)
                                }
                            }
                            .padding(vertical = 14.dp),
                    ) {
                        Text(
                            text = label,
                            fontSize = 17.sp,
                            lineHeight = 22.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (index == selected) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        } else {
                            Spacer(Modifier.width(20.dp))
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            }
        }
    }
}

/**
 * 键盘字体部位行：标题左、当前选择右对齐（15sp，v5r2 口径）＋箭头；
 * 与 NavRow 同高同字号，只把副标题改成右值。
 */
@Composable
private fun FontRoleRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    showDivider: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = onClick,
                )
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        if (showDivider && !pressed) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                thickness = 0.75.dp,
            )
        }
    }
}

/**
 * “启用键盘字体”开关的偏好键在 GlobalFonts.KEY_ENABLED（与 GlobalFonts
 * 各键同文件 `appearance_settings`）；开关经 GlobalFonts.setEnabled 落盘
 * （版本＋1、清缓存），typefaceFor() 有启用门，关即全部角色回落系统默认。
 * 开关关掉后各角色选择原样保留在偏好里，重开即恢复。
 */
private fun isFontEnabled(context: Context): Boolean = GlobalFonts.isEnabled(context)

private fun setFontEnabled(context: Context, enabled: Boolean) {
    GlobalFonts.setEnabled(context, enabled)
}

/** 字体角色名。 */
@Composable
private fun fontRoleLabel(role: FontRole): String = stringResource(
    when (role) {
        FontRole.KEY -> R.string.font_role_key
        FontRole.CANDIDATE -> R.string.font_role_candidate
        FontRole.COMMENT -> R.string.font_role_comment
        FontRole.INDEX -> R.string.font_role_index
        FontRole.POPUP -> R.string.font_role_popup
        FontRole.PREEDIT -> R.string.font_role_preedit
        FontRole.TOOLBAR -> R.string.font_role_toolbar
        FontRole.SIDEPANEL -> R.string.font_role_sidepanel
    },
)

/** 已导入字体文件的导入时间（文件列表标题用，可读信息）。 */
private fun importedFontTime(lastModifiedMs: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(lastModifiedMs))

/** 字体选择值（导入文件不显示无意义的内部 id）。 */
@Composable
private fun fontChoiceLabel(choice: FontChoice?): String = when (choice) {
    null, FontChoice.Follow -> stringResource(R.string.font_follow)
    is FontChoice.System -> when (choice.family) {
        "sans-serif" -> stringResource(R.string.font_sans)
        "serif" -> stringResource(R.string.font_serif)
        "monospace" -> stringResource(R.string.font_mono)
        else -> stringResource(R.string.font_follow)
    }
    is FontChoice.Imported -> stringResource(R.string.font_imported)
}
