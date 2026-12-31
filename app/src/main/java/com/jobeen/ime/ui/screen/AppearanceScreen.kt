// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import com.jobeen.ime.ui.theme.prism.PrismCorner

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import com.jobeen.ime.ui.theme.prism.PrismChevron
import com.jobeen.ime.ui.theme.prism.PrismHairline
import com.jobeen.ime.ui.theme.prism.PrismIconButton
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.jobeen.ime.R
import com.jobeen.ime.data.keyboard.theme.FontChoice
import com.jobeen.ime.data.keyboard.theme.FontRole
import com.jobeen.ime.data.keyboard.theme.GlobalFonts
import android.text.format.Formatter
import com.jobeen.ime.ui.screen.ScreenComponent.SingleChoiceDialog
import com.jobeen.ime.ui.screen.SettingsPageScaffold
import com.jobeen.ime.ui.theme.AppAppearanceMode
import com.jobeen.ime.ui.theme.prism.prismType
import com.jobeen.ime.ui.theme.prism.prismColors
import java.io.ByteArrayOutputStream
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 外观页：单分组页（2026-12-08 起不再是分类列表页）。
 * 设置二级页「键盘字体」直达字体分组、关于「外观与主题」与键盘调色板动作
 * 直达应用外观分组；本页只渲染 initialCategory 指定的一个分组，
 * 返回直接出页。两个分组的内容复用旧长页的各段，不新做设置项、
 * 不改行为。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceScreen(
    mode: AppAppearanceMode,
    onModeChange: (AppAppearanceMode) -> Unit,
    onBack: () -> Unit,
    // 直达分组：三处入口都带分类（设置二级页键盘字体 fonts、关于外观与主题
    // 与键盘调色板动作 app），调用方必须指定，不再有“未选分类”的状态。
    initialCategory: AppearanceCategory,
) {
    val context = LocalContext.current
    // 2026-12-06：删掉 showModeDialog / modeLabels / modeValues。顶栏那套
    // 「深浅模式」菜单已并入 PrismThemePage 的「主题模式」组，这里的对话框
    // 再没有任何地方把它置 true，是纯死代码（且是同一功能的第二入口）。

    // ---- 字体 ----
    var fontChoices by remember {
        mutableStateOf(FontRole.entries.associateWith { GlobalFonts.getChoice(context, it) })
    }
    var fontTarget by remember { mutableStateOf<FontRole?>(null) }
    var fontImportError by remember { mutableStateOf(false) }
    // 导入字体管理（施工单 9 特征 2）：列表在点行时现取，不在组合中做文件 IO。
    var showManageFonts by remember { mutableStateOf(false) }
    var managedFonts by remember { mutableStateOf<List<GlobalFonts.ImportedFont>>(emptyList()) }
    var fontDeleteTarget by remember { mutableStateOf<GlobalFonts.ImportedFont?>(null) }
    var pendingFontRole by remember { mutableStateOf<FontRole?>(null) }
    // 键盘字体页三段页签：0 字体文件 / 1 键盘字体 / 2 设置。
    var fontTab by remember { mutableStateOf(0) }
    var showAddFonts by remember { mutableStateOf(false) }
    var addRoleChoice by remember { mutableStateOf<FontChoice?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        managedFonts = GlobalFonts.listImported(context)
    }
    val fontImportScope = rememberCoroutineScope()
    val fontPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val role = pendingFontRole
        pendingFontRole = null
        if (uri == null) return@rememberLauncherForActivityResult
        fontImportError = false
        // 读流＋入库走 IO 协程（照云语音插件导入形态）：字体上限
        // 32MB，主线程同步读会冻住界面；结果回主线程更新状态。
        fontImportScope.launch {
        val imported = withContext(Dispatchers.IO) {
        runCatching {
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
        }
        when (imported) {
            is GlobalFonts.ImportResult.Ok -> {
                // 角色页导入＝导入并立即指派；字体文件页导入＝只入库。
                if (role != null) {
                    GlobalFonts.setChoice(context, role, FontChoice.Imported(imported.fileId))
                }
                managedFonts = GlobalFonts.listImported(context)
                fontChoices = FontRole.entries.associateWith { GlobalFonts.getChoice(context, it) }
            }
            else -> fontImportError = true
        }
        }
    }

    // 返回直接出页：分类列表页已删（2026-12-08），无分组栈、无列表
    // 状态；顶栏标题跟随入口行名（键盘字体／外观与主题），
    // 不再两处入口都落「外观」（2026-12-16 核查 D）。
    BackHandler { if (showAddFonts) showAddFonts = false else onBack() }
    SettingsPageScaffold(
        title = stringResource(
            when {
                showAddFonts -> R.string.keyboard_fonts_title
                initialCategory == AppearanceCategory.FONTS -> R.string.keyboard_fonts_title
                else -> R.string.appearance_theme_title
            },
        ),
        onBack = { if (showAddFonts) showAddFonts = false else onBack() },
        actions = {
            // 「键盘字体」页签右上角「+」：添加已导入的字体文件或系统字体。
            if (initialCategory == AppearanceCategory.FONTS && !showAddFonts && fontTab == 1) {
                PrismIconButton(
                    icon = Icons.Filled.Add,
                    contentDescription = "添加字体",
                    onClick = { showAddFonts = true },
                )
            }
        },
        overlay = {
            // 「字体文件」页签右下角「导入」按钮：只入库，不指派角色。
            if (initialCategory == AppearanceCategory.FONTS && !showAddFonts && fontTab == 0) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 20.dp, bottom = 112.dp)
                        .height(52.dp)
                        .clip(RoundedCornerShape(PrismCorner.menu))
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable {
                            pendingFontRole = null
                            fontImportError = false
                            fontPicker.launch(arrayOf("*/*"))
                        }
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "导入",
                        style = prismType.callout,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        },
    ) {
        when (initialCategory) {
            AppearanceCategory.FONTS -> {
                if (showAddFonts) {
                    // 添加字体：系统字体 / 已导入字体文件 → 选角色后生效。
                    HcCard {
                        Text(
                            text = "系统字体",
                            style = prismType.footnote,
                            color = prismColors.secondaryLabel,
                            modifier = Modifier.padding(vertical = 6.dp),
                        )
                        listOf(
                            "sans-serif" to R.string.font_sans,
                            "serif" to R.string.font_serif,
                            "monospace" to R.string.font_mono,
                        ).forEachIndexed { index, (family, labelRes) ->
                            if (index > 0) PrismHairline()
                            FontCardRow(
                                icon = Icons.Outlined.TextFields,
                                title = stringResource(labelRes),
                                subtitle = null,
                                onClick = { addRoleChoice = FontChoice.System(family) },
                                trailing = { PrismChevron() },
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    HcCard {
                        Text(
                            text = stringResource(R.string.font_imported),
                            style = prismType.footnote,
                            color = prismColors.secondaryLabel,
                            modifier = Modifier.padding(vertical = 6.dp),
                        )
                        if (managedFonts.isEmpty()) {
                            Text(
                                text = "点按「导入」添加 TTF / OTF 字体文件",
                                style = prismType.footnote,
                                color = prismColors.secondaryLabel,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        } else {
                            managedFonts.forEachIndexed { index, font ->
                                if (index > 0) PrismHairline()
                                FontCardRow(
                                    icon = Icons.Outlined.Description,
                                    title = font.fileId,
                                    subtitle = Formatter.formatFileSize(context, font.sizeBytes),
                                    onClick = { addRoleChoice = FontChoice.Imported(font.fileId) },
                                    trailing = { PrismChevron() },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                } else {
                    Spacer(Modifier.height(12.dp))
                    HcTabRow(
                        titles = listOf(
                            "字体文件",
                            stringResource(R.string.keyboard_fonts_title),
                            "设置",
                        ),
                        selectedIndex = fontTab,
                        onSelect = { fontTab = it },
                    )
                    Spacer(Modifier.height(12.dp))
                    if (fontImportError) {
                        Text(
                            text = stringResource(R.string.font_import_failed),
                            style = prismType.footnote,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                        )
                    }
                    when (fontTab) {
                        // 字体文件：已导入字体列表；空态圆形图标＋暂无数据＋提示。
                        0 -> {
                            if (managedFonts.isEmpty()) {
                                FontEmptyState(
                                    icon = Icons.Outlined.Description,
                                    title = "暂无数据",
                                    hint = "点按「导入」添加 TTF / OTF 字体文件",
                                )
                            } else {
                                HcCard {
                                    managedFonts.forEachIndexed { index, font ->
                                        val usedByLabels = mutableListOf<String>()
                                        for (role in font.usedBy) usedByLabels.add(fontRoleLabel(role))
                                        FontCardRow(
                                            icon = Icons.Outlined.Description,
                                            title = font.fileId,
                                            subtitle = Formatter.formatFileSize(context, font.sizeBytes) + " · " +
                                                if (usedByLabels.isEmpty()) {
                                                    stringResource(R.string.font_manage_unused)
                                                } else {
                                                    stringResource(
                                                        R.string.font_manage_used_by,
                                                        usedByLabels.joinToString("、"),
                                                    )
                                                },
                                            onClick = { fontDeleteTarget = font },
                                            trailing = {
                                                Box(
                                                    Modifier
                                                        .size(40.dp)
                                                        .clickable { fontDeleteTarget = font },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        Icons.Filled.Delete,
                                                        stringResource(R.string.font_delete),
                                                        tint = prismColors.secondaryLabel,
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                }
                                            },
                                        )
                                        if (index < managedFonts.lastIndex) PrismHairline()
                                    }
                                }
                            }
                        }
                        // 键盘字体：已指派角色的字体；空态＋右上角「+」添加。
                        1 -> {
                            val assignedRoles =
                                FontRole.entries.filter { fontChoices[it] != FontChoice.Follow }
                            if (assignedRoles.isEmpty()) {
                                FontEmptyState(
                                    icon = Icons.Outlined.TextFields,
                                    title = "暂无数据",
                                    hint = "点按右上角「+」添加已导入的字体文件或系统字体",
                                )
                            } else {
                                HcCard {
                                    assignedRoles.forEachIndexed { index, role ->
                                        val choice = fontChoices[role]
                                        FontCardRow(
                                            icon = Icons.Outlined.TextFields,
                                            title = if (choice is FontChoice.Imported) {
                                                choice.fileId
                                            } else {
                                                fontChoiceLabel(choice)
                                            },
                                            subtitle = fontRoleLabel(role),
                                            onClick = { fontTarget = role },
                                            trailing = {
                                                Box(
                                                    Modifier
                                                        .size(40.dp)
                                                        .clickable {
                                                            GlobalFonts.setChoice(
                                                                context, role, FontChoice.Follow,
                                                            )
                                                            fontChoices = FontRole.entries.associateWith {
                                                                GlobalFonts.getChoice(context, it)
                                                            }
                                                        },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        Icons.Filled.Delete,
                                                        stringResource(R.string.font_delete),
                                                        tint = prismColors.secondaryLabel,
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                }
                                            },
                                        )
                                        if (index < assignedRoles.lastIndex) PrismHairline()
                                    }
                                }
                            }
                        }
                        // 设置：全部角色指派（原字体页行）＋管理已导入字体。
                        else -> {
                            HcCard {
                                FontRole.entries.forEachIndexed { index, role ->
                                    if (index > 0) PrismHairline()
                                    FontCardRow(
                                        icon = Icons.Outlined.TextFields,
                                        title = fontRoleLabel(role),
                                        subtitle = fontChoiceLabel(fontChoices[role]),
                                        onClick = { fontTarget = role },
                                        trailing = { PrismChevron() },
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            HcCard {
                                FontCardRow(
                                    icon = Icons.Outlined.Description,
                                    title = stringResource(R.string.font_manage_imported),
                                    subtitle = stringResource(R.string.font_manage_imported_desc),
                                    onClick = {
                                        managedFonts = GlobalFonts.listImported(context)
                                        showManageFonts = true
                                    },
                                    trailing = { PrismChevron() },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }
            AppearanceCategory.APP -> {
                PrismThemePage(
                    mode = mode,
                    onModeChange = onModeChange,
                )
            }
        }
    }

    // 导入字体管理（施工单 9 特征 2）：列表＋逐个删除确认；删除后 purge
    // 由 GlobalFonts.deleteImported 一次完成（删文件＋清引用＋版本＋1＋清缓存）。
    if (showManageFonts) {
        SettingsDialog(
            onDismissRequest = { showManageFonts = false },
            title = stringResource(R.string.font_manage_imported),
            body = {
                Column {
                    if (managedFonts.isEmpty()) {
                        Text(
                            text = stringResource(R.string.font_manage_empty),
                            style = prismType.footnote,
                            color = prismColors.secondaryLabel,
                        )
                    } else {
                        for (font in managedFonts) {
                            val usedByLabels = mutableListOf<String>()
                            for (role in font.usedBy) usedByLabels.add(fontRoleLabel(role))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = font.fileId,
                                        style = prismType.callout,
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
                                        style = prismType.footnote,
                                        color = prismColors.secondaryLabel,
                                    )
                                }
                                IconButton(modifier = Modifier.size(40.dp), onClick = { fontDeleteTarget = font }) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = stringResource(R.string.font_delete),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            actions = listOf(
                SettingsDialogAction(
                    text = stringResource(R.string.cancel),
                    onClick = { showManageFonts = false },
                ),
            ),
        )
    }

    val deleteTarget = fontDeleteTarget
    if (deleteTarget != null) {
        val usedByLabels = mutableListOf<String>()
        for (role in deleteTarget.usedBy) usedByLabels.add(fontRoleLabel(role))
        SettingsConfirmDialog(
            onDismissRequest = { fontDeleteTarget = null },
            title = deleteTarget.fileId,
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
                managedFonts = GlobalFonts.listImported(context)
                fontChoices = FontRole.entries.associateWith { GlobalFonts.getChoice(context, it) }
                fontDeleteTarget = null
            },
            dismissText = stringResource(R.string.cancel),
            confirmColor = MaterialTheme.colorScheme.error,
        )
    }

    val role = fontTarget
    if (role != null) {
        val fontLabels = listOf(
            stringResource(R.string.font_follow),
            stringResource(R.string.font_sans),
            stringResource(R.string.font_serif),
            stringResource(R.string.font_mono),
            stringResource(R.string.font_import),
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
        SingleChoiceDialog(
            title = fontRoleLabel(role),
            options = fontLabels,
            selectedIndex = selected,
            onSelect = { index ->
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
                fontChoices = FontRole.entries.associateWith { GlobalFonts.getChoice(context, it) }
            },
            onDismiss = { fontTarget = null },
        )
    }

    val pendingChoice = addRoleChoice
    if (pendingChoice != null) {
        val roleLabels = ArrayList<String>()
        for (role in FontRole.entries) roleLabels.add(fontRoleLabel(role))
        SingleChoiceDialog(
            title = "选择角色",
            options = roleLabels,
            selectedIndex = -1,
            onSelect = { index ->
                val role = FontRole.entries[index]
                GlobalFonts.setChoice(context, role, pendingChoice)
                fontChoices = FontRole.entries.associateWith { GlobalFonts.getChoice(context, it) }
                addRoleChoice = null
                showAddFonts = false
            },
            onDismiss = { addRoleChoice = null },
        )
    }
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

/** 字体选择副标题（导入文件不显示无意义的内部 id）。 */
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

/** 外观页直达分组：字体页（设置二级页键盘字体）与应用外观页（关于外观与主题／键盘调色板动作）。 */
enum class AppearanceCategory { FONTS, APP }


/** 字体空态：圆形底图标＋「暂无数据」＋灰色提示。 */
@Composable
private fun FontEmptyState(
    icon: ImageVector,
    title: String,
    hint: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(prismColors.fill),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = prismColors.secondaryLabel,
                modifier = Modifier.size(36.dp),
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = title,
            style = prismType.subheadline,
            color = prismColors.label,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = hint,
            style = prismType.footnote,
            color = prismColors.secondaryLabel,
            textAlign = TextAlign.Center,
        )
    }
}

/** 字体页卡内一行：主题色图标＋标题（＋副标题）＋尾随控件（›／删除）。 */
@Composable
private fun FontCardRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .rowAnchor(title)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = prismType.callout,
                color = prismColors.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = prismType.footnote,
                    color = prismColors.secondaryLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        trailing()
    }
}
