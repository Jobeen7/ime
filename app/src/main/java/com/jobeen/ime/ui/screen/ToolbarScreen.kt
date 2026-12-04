// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.R
import com.jobeen.ime.input.panel.toolbar.CustomButtonSlot
import com.jobeen.ime.input.panel.toolbar.CustomDisplayKind
import com.jobeen.ime.input.panel.toolbar.NamedFunction
import com.jobeen.ime.input.panel.toolbar.ToolbarActionBinding
import com.jobeen.ime.input.panel.toolbar.ToolbarButtonEntry
import com.jobeen.ime.input.panel.toolbar.ToolbarConfig
import com.jobeen.ime.input.panel.toolbar.ToolbarCustomButton
import com.jobeen.ime.input.panel.toolbar.ToolbarCustomConfig
import com.jobeen.ime.input.panel.toolbar.ToolbarSkinState
import com.jobeen.ime.input.panel.toolbar.ToolbarUserData
import com.jobeen.ime.input.panel.toolbar.ToolbarUserStore
import com.jobeen.ime.skin.icon.MaterialSymbols
import com.jobeen.ime.skin.model.WhitelistAction
import com.jobeen.ime.skin.diag.DiagLog
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.ui.screen.ScreenComponent.NavRow
import com.jobeen.ime.ui.screen.ScreenComponent.SliderRow
import com.jobeen.ime.ui.screen.ScreenComponent.SingleChoiceDialog
import com.jobeen.ime.ui.screen.ScreenComponent.SwitchRow
import java.io.File
import java.util.UUID

/**
 * App 内工具栏页（2026-10-29 工具栏编辑轮；2026-12-04 v5 一页重排）。
 *
 * 分层与存储见 [ToolbarUserStore]：用户编辑按皮肤 id 分键，
 * 胜过皮肤工具栏；皮肤未定义处回落出厂默认。编辑在工具栏
 * 下次刷新时生效（键盘重开或皮肤／主题刷新，与皮肤工具栏
 * 改动同口径）。
 *
 * v5 单页结构：默认工具栏行（只作展示）＋按钮各一行
 * （图标＋名·id＋开关＋上移／下移／删除）＋隐藏工具栏开关
 * 同在一张卡里，下方添加按钮药丸；旧的“工具栏页＋编辑按钮
 * 子页”两页结构已删。进页即以生效列起步编辑草稿（与旧
 * enterEdit 同口径），只看不改不写盘。添加／图标选择／
 * 自定义按钮表单仍为对话框。
 */
/**
 * 编辑草稿列的保存器（U-M1）：ToolbarButtonEntry 只有 ref＋enabled，
 * 展平成字符串表保存（不拼分隔符，ref 含任意字符也安全），按对还原。
 */
private val toolbarEntryListSaver: Saver<List<ToolbarButtonEntry>, List<String>> = Saver(
    save = { entries -> entries.flatMap { listOf(it.ref, it.enabled.toString()) } },
    restore = { flat ->
        flat.chunked(2).mapNotNull { pair ->
            pair.getOrNull(0)?.let { ToolbarButtonEntry(it, pair.getOrNull(1).toBoolean()) }
        }
    },
)
private val nullableToolbarEntryListSaver: Saver<List<ToolbarButtonEntry>?, List<String>> = Saver(
    // 不直接调 toolbarEntryListSaver.save：Saver.save 是 SaverScope 上的
    // 成员扩展，let 内收不到接收者；直接内联同一段扁平化逻辑。
    save = { entries -> entries?.flatMap { listOf(it.ref, it.enabled.toString()) } },
    restore = { flat -> toolbarEntryListSaver.restore(flat) },
)

/**
 * 图标覆盖草稿的保存器（与编辑草稿列同式）：map 展平成
 * [k1, v1, k2, v2, …] 保存，按对还原。
 */
private val toolbarIconMapSaver: Saver<Map<String, String>, List<String>> = Saver(
    save = { map -> map.flatMap { (k, v) -> listOf(k, v) } },
    restore = { flat ->
        flat.chunked(2).mapNotNull { pair ->
            pair.getOrNull(0)?.let { it to (pair.getOrNull(1) ?: "") }
        }.toMap()
    },
)

@Composable
fun ToolbarScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val storeFile = remember { File(context.filesDir, ToolbarUserStore.FILE_NAME) }
    val imageDir = remember { File(context.filesDir, ToolbarUserStore.IMAGE_DIR) }
    // 当前皮肤 id：current() 触发持久化 verified 记录加载，与输入
    // 服务面板创建后的 peek() 口径一致（设置页进程可能尚未加载
    // 快照，直接 peek 会误取 builtin 键、与键盘侧串台）。
    val skinId = remember {
        ToolbarUserStore.BUILTIN_SKIN_KEY
    }
    var data by remember { mutableStateOf(ToolbarUserStore.load(storeFile).data) }
    // v5 单页：进页即以生效列起步编辑草稿（与旧 enterEdit 同口径，
    // 不再经“编辑按钮”行二次进入；旋转／进程重建由 rememberSaveable
    // 恢复草稿，不重起步）。草稿列用上方的保存器；data 本身由防抖盘
    // ＋退出刷盘覆盖，不进 rememberSaveable。
    // 编辑目标列：null＝当前皮肤默认列；toolbarId＝该自定义栏的列。
    // 编辑草稿（仅皮肤默认列起步情形）：seed == null 表示非起步
    // （用户列非空或自定义栏编辑），草稿即当前列；seed 非空时
    // 草稿起步于生效列，且仅草稿与起步列不同时才写盘。
    val initialSkinState = data.skins[skinId] ?: ToolbarSkinState()
    var editToolbarId by rememberSaveable {
        mutableStateOf(initialSkinState.activeToolbarId)
    }
    var editSeed by rememberSaveable(stateSaver = nullableToolbarEntryListSaver) {
        mutableStateOf(
            if (initialSkinState.activeToolbarId == null &&
                initialSkinState.buttons.isEmpty()
            ) {
                ToolbarUserStore.seedEntries(null)
            } else null,
        )
    }
    var editDraft by rememberSaveable(stateSaver = toolbarEntryListSaver) {
        mutableStateOf(
            if (initialSkinState.activeToolbarId == null &&
                initialSkinState.buttons.isEmpty()
            ) {
                ToolbarUserStore.seedEntries(null)
            } else if (initialSkinState.activeToolbarId != null) {
                data.customToolbars[initialSkinState.activeToolbarId]?.buttons
                    ?: initialSkinState.buttons
            } else {
                initialSkinState.buttons
            },
        )
    }
    // 图标覆盖草稿（与编辑草稿列同步；写盘与列表写盘同目标）。
    var editIconDraft by rememberSaveable(stateSaver = toolbarIconMapSaver) {
        mutableStateOf(
            if (initialSkinState.activeToolbarId != null) {
                data.customToolbars[initialSkinState.activeToolbarId]?.iconOverrides
                    ?: initialSkinState.iconOverrides
            } else {
                initialSkinState.iconOverrides
            },
        )
    }
    // 图标选择对话框目标：null＝关闭；ref＝正在改图标的按钮。
    var iconPickerRef by rememberSaveable { mutableStateOf<String?>(null) }
    // 自定义按钮表单目标：null＝新建；id＝编辑既有定义。
    var customFormId by rememberSaveable { mutableStateOf<String?>(null) }
    // 对话框态：添加／自定义按钮表单均为对话框（页式入口已拆除）；
    // customFormId 沿用“null＝新建、id＝编辑”语义。
    var addDialog by rememberSaveable { mutableStateOf(false) }
    var customFormOpen by rememberSaveable { mutableStateOf(false) }

    fun persist(next: ToolbarUserData) {
        data = next
        ToolbarUserStore.saveDebounced(storeFile, next)
    }
    // 退出前刷盘：500ms 防抖内返回不丢最后一次编辑。
    DisposableEffect(Unit) {
        onDispose { ToolbarUserStore.flush() }
    }

    fun currentSkinState(): ToolbarSkinState =
        data.skins[skinId] ?: ToolbarSkinState()

    fun activeToolbar(): ToolbarCustomConfig? =
        currentSkinState().activeToolbarId?.let { data.customToolbars[it] }

    fun currentList(): List<ToolbarButtonEntry> =
        editToolbarId?.let { data.customToolbars[it]?.buttons }
            ?: currentSkinState().buttons

    /** 当前编辑目标的图标覆盖（皮肤默认列或当前自定义栏）。 */
    fun currentIcons(): Map<String, String> =
        editToolbarId?.let { data.customToolbars[it]?.iconOverrides }
            ?: currentSkinState().iconOverrides

    fun setCurrentList(
        list: List<ToolbarButtonEntry>,
        icons: Map<String, String> = currentIcons(),
    ) {
        val next = if (editToolbarId == null) {
            data.copy(
                skins = data.skins + (
                    skinId to currentSkinState().copy(buttons = list, iconOverrides = icons)
                ),
            )
        } else {
            val config = data.customToolbars[editToolbarId] ?: return
            data.copy(
                customToolbars = data.customToolbars +
                    (editToolbarId!! to config.copy(buttons = list, iconOverrides = icons)),
            )
        }
        persist(next)
    }

    /** 图标覆盖写盘（与列表写盘同目标；图标改动本身即写盘，不受列表起步门控约束）。 */
    fun setCurrentIcons(icons: Map<String, String>) {
        setCurrentList(currentList(), icons)
    }

    /** 图标覆盖提交：草稿＋写盘。 */
    fun applyEditIcons(icons: Map<String, String>) {
        editIconDraft = icons
        setCurrentIcons(icons)
    }

    /** 草稿提交：非起步情形、或草稿与起步列不同时才写盘。 */
    fun applyEditList(next: List<ToolbarButtonEntry>) {
        editDraft = next
        // 删钮连同删其图标覆盖（悬空覆盖渲染层本就忽略，此处顺手清掉、
        // 不让配置里攒陈旧项；与列表同一次写盘带走）。
        val pruned = editIconDraft.filterKeys { ref -> next.any { it.ref == ref } }
        if (pruned != editIconDraft) editIconDraft = pruned
        if (ToolbarUserStore.shouldPersistEdit(editSeed, next)) setCurrentList(next, pruned)
    }

    SettingsPageScaffold(
        title = stringResource(R.string.toolbar_title),
        onBack = {
            if (customFormOpen) customFormOpen = false
            else if (addDialog) addDialog = false
            else if (iconPickerRef != null) iconPickerRef = null
            else onBack()
        },
    ) {
        // v5 单页：默认行＋按钮行＋隐藏开关同在一张卡里（见 ToolbarSinglePage）。
        // 添加／图标选择／自定义按钮表单均为对话框（见下方的对话框挂载）。
        ToolbarSinglePage(
            data = data,
            skinId = skinId,
            activeToolbar = activeToolbar(),
            hideToolbar = data.hideToolbar,
            onHideChange = { persist(data.copy(hideToolbar = it)) },
            list = editDraft,
            onListChange = ::applyEditList,
            defOf = { data.customButtons[it] },
            onAdd = { addDialog = true },
            onEditCustom = { id ->
                customFormId = id
                customFormOpen = true
            },
            onIconPick = { iconPickerRef = it },
        )
        if (addDialog) {
            ToolbarAddDialog(
                list = editDraft,
                customButtons = data.customButtons,
                onAddPool = { id ->
                    applyEditList(editDraft + ToolbarButtonEntry(id))
                    addDialog = false
                },
                onAddCustom = { id ->
                    applyEditList(editDraft + ToolbarButtonEntry(id))
                    addDialog = false
                },
                onNewCustom = {
                    customFormId = null
                    customFormOpen = true
                    addDialog = false
                },
                onDismiss = { addDialog = false },
            )
        }
        if (iconPickerRef != null) {
            ToolbarIconPickerDialog(
                ref = iconPickerRef!!,
                current = editIconDraft[iconPickerRef],
                imageDir = imageDir,
                onSelect = { iconId ->
                    val ref = iconPickerRef!!
                    val next = if (iconId == null) editIconDraft - ref
                    else editIconDraft + (ref to iconId)
                    applyEditIcons(next)
                    iconPickerRef = null
                },
                onDismiss = { iconPickerRef = null },
            )
        }
        if (customFormOpen) {
            ToolbarCustomFormDialog(
                existing = customFormId?.let { data.customButtons[it] },
                imageDir = imageDir,
                namedFunctions = data.namedFunctions,
                onSave = { def, isNew ->
                    var next = data.copy(
                        customButtons = data.customButtons + (def.id to def),
                    )
                    // 新建保存后进当前列（列表未满时；满则只存定义）。
                    // 编辑页内新建走草稿：追加到草稿，草稿与起步列不同
                    // 才连同列写盘（加钮恒不同；只看不改不写盘）。
                    if (isNew && editDraft.size < ToolbarUserStore.MAX_BUTTONS) {
                        val draftNext = editDraft + ToolbarButtonEntry(def.id)
                        editDraft = draftNext
                        if (ToolbarUserStore.shouldPersistEdit(editSeed, draftNext)) {
                            next = if (editToolbarId == null) {
                                val state = next.skins[skinId] ?: ToolbarSkinState()
                                next.copy(
                                    skins = next.skins +
                                        (skinId to state.copy(buttons = draftNext)),
                                )
                            } else {
                                val config = next.customToolbars[editToolbarId]
                                if (config != null) {
                                    next.copy(
                                        customToolbars = next.customToolbars +
                                            (editToolbarId!! to config.copy(
                                                buttons = draftNext,
                                            )),
                                    )
                                } else next
                            }
                        }
                    } else if (isNew && currentList().size < ToolbarUserStore.MAX_BUTTONS) {
                        if (editToolbarId == null) {
                            val state = next.skins[skinId] ?: ToolbarSkinState()
                            next = next.copy(
                                skins = next.skins +
                                    (skinId to state.copy(
                                        buttons = state.buttons + ToolbarButtonEntry(def.id),
                                    )),
                            )
                        } else {
                            val config = next.customToolbars[editToolbarId]
                            if (config != null) {
                                next = next.copy(
                                    customToolbars = next.customToolbars +
                                        (editToolbarId!! to config.copy(
                                            buttons = config.buttons + ToolbarButtonEntry(def.id),
                                        )),
                                )
                            }
                        }
                    }
                    persist(next)
                    customFormOpen = false
                },
                onDelete = { def ->
                    val removedLists: (List<ToolbarButtonEntry>) -> List<ToolbarButtonEntry> =
                        { list -> list.filter { it.ref != def.id } }
                    // 删定义连同删其图标覆盖（自定义钮的覆盖本就不渲染，
                    // 但删定义时一并清掉、不留悬空项）。
                    val iconImageFiles = (
                        data.skins.values.mapNotNull { it.iconOverrides[def.id] } +
                            data.customToolbars.values.mapNotNull { it.iconOverrides[def.id] }
                        ).filter { it.startsWith(ToolbarUserStore.IMAGE_ICON_PREFIX) }
                        .mapNotNull {
                            ToolbarUserStore.sanitizeImageFile(
                                it.removePrefix(ToolbarUserStore.IMAGE_ICON_PREFIX),
                            )
                        }
                    var next = data.copy(
                        customButtons = data.customButtons - def.id,
                        customToolbars = data.customToolbars.mapValues { (_, config) ->
                            config.copy(
                                buttons = removedLists(config.buttons),
                                iconOverrides = config.iconOverrides - def.id,
                            )
                        },
                        skins = data.skins.mapValues { (_, state) ->
                            state.copy(
                                buttons = removedLists(state.buttons),
                                iconOverrides = state.iconOverrides - def.id,
                            )
                        },
                    )
                    if (def.kind == CustomDisplayKind.IMAGE) {
                        ToolbarUserStore.sanitizeImageFile(def.imageFile)?.let { name ->
                            runCatching { File(imageDir, name).delete() }
                        }
                    }
                    iconImageFiles.forEach { name ->
                        runCatching { File(imageDir, name).delete() }
                    }
                    persist(next)
                    customFormOpen = false
                },
                onDismiss = { customFormOpen = false },
            )
        }
    }
}

/**
 * v5 单页（屏 23）：默认工具栏行＋按钮各一行＋隐藏工具栏开关
 * 同在一张卡里，下方添加按钮药丸。旧的“工具栏页＋编辑按钮子页”
 * 两页结构已删；按钮行的开关／上移／下移／删除走旧编辑页同一批
 * 回调（[onListChange] 经起步门控写盘，见 [ToolbarUserStore.shouldPersistEdit]）。
 *
 * 行图标取键盘渲染层同一批资产（见 [toolbarButtonIconRes]）；
 * 无对应资产的按钮（撤销／重做／自定义钮）留空位对齐。
 * 点图标进图标选择（池钮）／按钮表单（自定义钮），与旧图标行同口；
 * 自定义钮点名·id 同样进表单。
 */
@Composable
private fun ToolbarSinglePage(
    data: ToolbarUserData,
    skinId: String,
    activeToolbar: ToolbarCustomConfig?,
    hideToolbar: Boolean,
    onHideChange: (Boolean) -> Unit,
    list: List<ToolbarButtonEntry>,
    onListChange: (List<ToolbarButtonEntry>) -> Unit,
    defOf: (String) -> ToolbarCustomButton?,
    onAdd: () -> Unit,
    onEditCustom: (String) -> Unit,
    onIconPick: (String) -> Unit,
) {
    var deleteIndex by remember { mutableStateOf<Int?>(null) }
    val state = data.skins[skinId] ?: ToolbarSkinState()
    // 皮肤 v3 死壳删除后无皮肤栏按钮 id，计数恒回落默认 5 项。
    val currentCount = ToolbarUserStore.mainPageCount(
        skinId,
        data,
        null,
    )
    // 主页计数诊断（2026-11-02 修复批，2026-11-06 改与 resolve 同口径）：
    // 只在生效列变化时记一次，来源列按 resolve 抉择判定——栏 id 悬空
    // 时 resolve 直接回落皮肤／默认、不看用户列，便于下次主页与键盘
    // 实际渲染计数不一致时直接定位是哪一列胜出。
    LaunchedEffect(state, activeToolbar, data.customButtons) {
        val source = when {
            ToolbarUserStore.resolve(skinId, data) == null -> "default"
            state.activeToolbarId != null -> "active"
            else -> "user"
        }
        DiagLog.d(
            "toolbar", "main_page_count",
            mapOf(
                "count" to currentCount,
                "source" to source,
                "activeEnabled" to (activeToolbar?.buttons?.count { it.enabled } ?: -1),
                "userEnabled" to state.buttons.count { it.enabled },
            ),
        )
    }
    GroupCard {
        // 默认工具栏行：只作展示（不可点，无箭头；v5r4 核过留原样），
        // 标题＝当前栏名（无自定义栏时“默认工具栏”），值右对齐。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.List,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = activeToolbar?.name ?: stringResource(R.string.toolbar_default),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.toolbar_button_count, currentCount),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (list.isEmpty()) {
            Text(
                text = stringResource(R.string.toolbar_empty_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        }
        list.forEachIndexed { index, entry ->
            val customDef = if (ToolbarUserStore.isCustomRef(entry.ref)) {
                defOf(entry.ref)
            } else null
            ToolbarButtonRow(
                entry = entry,
                index = index,
                count = list.size,
                customDef = customDef,
                onToggle = { checked ->
                    val next = list.toMutableList()
                    next[index] = entry.copy(enabled = checked)
                    onListChange(next)
                },
                onMoveUp = {
                    if (index > 0) {
                        val next = list.toMutableList()
                        next[index] = next[index - 1].also { next[index - 1] = next[index] }
                        onListChange(next)
                    }
                },
                onMoveDown = {
                    if (index < list.size - 1) {
                        val next = list.toMutableList()
                        next[index] = next[index + 1].also { next[index + 1] = next[index] }
                        onListChange(next)
                    }
                },
                onDelete = { deleteIndex = index },
                onIconClick = {
                    if (customDef != null) onEditCustom(entry.ref)
                    else onIconPick(entry.ref)
                },
                onNameClick = if (customDef != null) {
                    { onEditCustom(entry.ref) }
                } else null,
            )
        }
        // 隐藏工具栏：全局开关（不分皮肤），开＝只藏中间按钮区
        // （首尾固定槽与候选不受影响，条高不变），改动在工具栏
        // 下次刷新时生效（与工具栏编辑同口径）。
        SwitchRow(
            title = stringResource(R.string.toolbar_hide_toolbar),
            subtitle = stringResource(R.string.ui_toolbar_hide_desc),
            checked = hideToolbar,
            onCheckedChange = onHideChange,
            verticalPadding = 14.dp,
            showDivider = false,
        )
    }
    Spacer(Modifier.height(16.dp))
    val full = list.size >= ToolbarUserStore.MAX_BUTTONS
    // 添加钮：居中药丸（与旧编辑页同形；页内居中，不做真悬浮）。
    Row(
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Button(
            onClick = onAdd,
            enabled = !full,
        ) {
            Icon(imageVector = Icons.Filled.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(text = stringResource(R.string.toolbar_add_button))
        }
    }
    if (full) {
        Text(
            text = stringResource(R.string.toolbar_full_note, ToolbarUserStore.MAX_BUTTONS),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    Spacer(Modifier.height(20.dp))
    val doomed = deleteIndex?.let { list.getOrNull(it) }
    if (doomed != null) {
        SettingsDialog(
            onDismissRequest = { deleteIndex = null },
            title = stringResource(R.string.toolbar_delete_button_title),
            description = stringResource(R.string.toolbar_delete_button_note),
            actions = listOf(
                SettingsDialogAction(
                    text = stringResource(R.string.cancel),
                    onClick = { deleteIndex = null },
                ),
                SettingsDialogAction(
                    text = stringResource(R.string.toolbar_delete),
                    color = MaterialTheme.colorScheme.error,
                    onClick = {
                        val next = list.toMutableList()
                        next.removeAt(deleteIndex!!)
                        onListChange(next)
                        deleteIndex = null
                    },
                ),
            ),
        )
    }
}

/**
 * 按钮行（v5 屏 23）：图标＋名·id＋开关＋上移／下移／删除，
 * 与键盘菜单管理页同款行（见 KeyboardMenuSettingsScreen）。
 * 图标点按进图标选择／自定义钮表单（功能保留，旧图标行同口）。
 */
@Composable
private fun ToolbarButtonRow(
    entry: ToolbarButtonEntry,
    index: Int,
    count: Int,
    customDef: ToolbarCustomButton?,
    onToggle: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
    onIconClick: () -> Unit,
    onNameClick: (() -> Unit)?,
) {
    // 名·id（名上 id 下）；与旧编辑页同一口径，自定义钮靠内部标识
    //（custom:xxxxxxxx）区分同名钮。
    val label = if (customDef != null) {
        when {
            customDef.kind == CustomDisplayKind.IMAGE ->
                stringResource(R.string.toolbar_image_button)
            else -> customDef.display
        }
    } else if (ToolbarUserStore.isCustomRef(entry.ref)) {
        entry.ref
    } else {
        ToolbarConfig.item(entry.ref)?.label ?: entry.ref
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val iconRes = toolbarButtonIconRes(entry.ref)
        if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .size(22.dp)
                    .clickable { onIconClick() },
            )
        } else {
            Spacer(Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .then(
                    if (onNameClick != null) {
                        Modifier.clickable { onNameClick() }
                    } else Modifier,
                ),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = entry.ref,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = entry.enabled,
            onCheckedChange = onToggle,
        )
        IconButton(
            onClick = onMoveUp,
            enabled = index > 0,
        ) {
            Icon(
                imageVector = Icons.Filled.ArrowUpward,
                contentDescription = stringResource(R.string.toolbar_move_up),
            )
        }
        IconButton(
            onClick = onMoveDown,
            enabled = index < count - 1,
        ) {
            Icon(
                imageVector = Icons.Filled.ArrowDownward,
                contentDescription = stringResource(R.string.toolbar_move_down),
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Filled.Delete,
                contentDescription = stringResource(R.string.toolbar_delete),
                tint = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/**
 * 按钮行图标：取键盘渲染层同一批资产（KawaiiPanelView／KawaiiPanel
 * 传给 ToolbarRendererResources 的那批 drawable）；无对应资产的
 * 池钮（撤销／重做，渲染层走 Material Symbols）与自定义钮返回
 * null，行内留空位对齐。图标覆盖不改变行图标（覆盖只影响键盘
 * 渲染，见 ToolbarRenderer.iconFor）。
 */
private fun toolbarButtonIconRes(ref: String): Int? = when (ref) {
    "emoji" -> R.drawable.ic_toolbar_emoji
    "select_all" -> R.drawable.ic_toolbar_select_all
    "copy" -> R.drawable.ic_toolbar_copy
    "paste" -> R.drawable.ic_toolbar_paste
    "clipboard" -> R.drawable.ic_keyboard_clipboard
    "symbol" -> R.drawable.ic_keyboard_symbol
    "voice" -> R.drawable.ic_keyboard_voice
    "cursor" -> R.drawable.ic_keyboard_cursor_move
    "traditional_chinese" -> R.drawable.ic_keyboard_traditional_ch
    "command_panel" -> R.drawable.ic_toolbar_command_panel
    "voice_plugin" -> R.drawable.ic_keyboard_tune
    "phrases" -> R.drawable.ic_keyboard_star_david
    "palette" -> R.drawable.ic_keyboard_palette
    else -> null
}

/**
 * 图标选择对话框：默认（恢复默认图标）／内置图标（池子各钮的
 * 默认图标，按池子实时取，命令面板／语音插件等新项自动在列）／
 * 符号（Material Symbols 注册表）／上传图片（走自定义按钮
 * IMAGE 同款选图／存图，5MB 上限）。选后立即回调，不另存按钮。
 */
@Composable
private fun ToolbarIconPickerDialog(
    ref: String,
    current: String?,
    imageDir: File,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var imageError by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        imageError = false
        val imported = importToolbarImage(context, imageDir, uri)
        if (imported != null) {
            // 换掉旧上传图：旧文件一并删掉，不在图目录里攒孤儿。
            current?.takeIf { it.startsWith(ToolbarUserStore.IMAGE_ICON_PREFIX) }?.let { old ->
                ToolbarUserStore.sanitizeImageFile(
                    old.removePrefix(ToolbarUserStore.IMAGE_ICON_PREFIX),
                )?.let { name -> runCatching { File(imageDir, name).delete() } }
            }
            onSelect(ToolbarUserStore.IMAGE_ICON_PREFIX + imported)
        } else {
            imageError = true
        }
    }
    SettingsDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.toolbar_icon_title),
        body = {
            Column {
                Text(
                    text = ToolbarConfig.item(ref)?.label ?: ref,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(text = stringResource(R.string.ui_toolbar_icon_search_desc)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                )
                if (current != null) {
                    ToolbarIconPickRow(
                        text = stringResource(R.string.toolbar_icon_default),
                        selected = false,
                        onClick = { onSelect(null) },
                    )
                }
                ToolbarIconSectionHeader(stringResource(R.string.toolbar_icon_builtin))
                ToolbarConfig.POOL.filter {
                    query.isBlank() ||
                        it.label.contains(query, ignoreCase = true) ||
                        it.id.contains(query, ignoreCase = true)
                }.forEach { item ->
                    ToolbarIconPickRow(
                        text = "${item.label} · ${item.id}",
                        selected = current == item.id,
                        onClick = { onSelect(item.id) },
                    )
                }
                ToolbarIconSectionHeader(stringResource(R.string.toolbar_icon_symbols))
                MaterialSymbols.NAMES.keys.sorted().filter {
                    query.isBlank() || it.contains(query, ignoreCase = true)
                }.forEach { name ->
                    ToolbarIconPickRow(
                        text = name,
                        selected = current == name,
                        onClick = { onSelect(name) },
                    )
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { imagePicker.launch(arrayOf("image/*")) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = stringResource(R.string.toolbar_icon_upload_image))
                }
                if (imageError) {
                    Text(
                        text = stringResource(R.string.toolbar_image_error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        },
        actions = listOf(
            SettingsDialogAction(
                text = stringResource(R.string.cancel),
                onClick = onDismiss,
            ),
        ),
    )
}

@Composable
private fun ToolbarIconSectionHeader(text: String) {
    // 节标题走 SettingsGroup 分组标题口径（17sp/22sp SemiBold 次字色）。
    Text(
        text = text,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp, bottom = 6.dp),
    )
}

/** 图标选择行（与添加按钮对话框同式：名在左，已选灰字在右）。 */
@Composable
private fun ToolbarIconPickRow(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { this.selected = selected }
            .clickable { onClick() }
            .padding(vertical = 12.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Text(
                text = stringResource(R.string.toolbar_icon_selected),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 动作名（资源文案，与白名单一一对应）。 */
@Composable
internal fun whitelistActionLabel(action: WhitelistAction): String = stringResource(
    when (action) {
        WhitelistAction.COMMIT_DIRECT -> R.string.action_commit_direct
        WhitelistAction.LITERAL_NEWLINE -> R.string.action_literal_newline
        WhitelistAction.ENTER -> R.string.action_enter
        WhitelistAction.DELETE -> R.string.action_delete
        WhitelistAction.DELETE_FORWARD -> R.string.action_delete_forward
        WhitelistAction.SPACE -> R.string.action_space
        WhitelistAction.CURSOR_LEFT -> R.string.action_cursor_left
        WhitelistAction.CURSOR_RIGHT -> R.string.action_cursor_right
        WhitelistAction.ROTATE_SCHEMA -> R.string.action_rotate_schema
        WhitelistAction.OPEN_SCHEMA_PICKER -> R.string.action_open_schema_picker
        WhitelistAction.SWITCH_SCHEMA -> R.string.action_switch_schema
        WhitelistAction.SWITCH_SYSTEM_IME -> R.string.action_switch_system_ime
        WhitelistAction.OPEN_SYSTEM_IME_PICKER -> R.string.action_open_system_ime_picker
        WhitelistAction.HIDE_KEYBOARD -> R.string.action_hide_keyboard
        WhitelistAction.CAPS -> R.string.action_caps
        WhitelistAction.SWITCH_LAYOUT -> R.string.action_switch_layout
        WhitelistAction.RESUME -> R.string.action_resume
        WhitelistAction.CLEAR -> R.string.action_clear
        WhitelistAction.UNDO -> R.string.action_undo
        WhitelistAction.REDO -> R.string.action_redo
        WhitelistAction.VOICE_INPUT -> R.string.action_voice_input
        // P3 新增通知动作（工具栏按钮亦可指派，执行见 KeyOverrideApplier）。
        WhitelistAction.CHARACTER -> R.string.action_character
        WhitelistAction.SEND_KEYS -> R.string.action_send_keys
        WhitelistAction.SEND_KEY_EVENT -> R.string.action_send_key_event
        WhitelistAction.RIME_OPTION -> R.string.action_rime_option
        WhitelistAction.DELAY -> R.string.action_delay
        WhitelistAction.SNIPPET -> R.string.action_snippet
        WhitelistAction.TOGGLE_ASCII_MODE -> R.string.action_toggle_ascii_mode
        WhitelistAction.TAB -> R.string.action_tab
        WhitelistAction.ESCAPE -> R.string.action_escape
        WhitelistAction.COMMAND -> R.string.action_command
        WhitelistAction.CONTROL -> R.string.action_control
        WhitelistAction.OPTION -> R.string.action_option
        WhitelistAction.HOME -> R.string.action_home
        WhitelistAction.END -> R.string.action_end
        WhitelistAction.SETTINGS -> R.string.action_settings
        WhitelistAction.SYSTEM_SETTINGS -> R.string.action_system_settings
        WhitelistAction.NONE -> R.string.action_none
        WhitelistAction.DISMISS_KEYBOARD -> R.string.action_dismiss_keyboard
        WhitelistAction.OPEN_URL -> R.string.action_open_url
        WhitelistAction.RETURN_PRIMARY_KEYBOARD -> R.string.action_return_primary_keyboard
        WhitelistAction.RETURN_LAST_KEYBOARD -> R.string.action_return_last_keyboard
        WhitelistAction.MOMENTARY_SHIFT -> R.string.action_momentary_shift
        WhitelistAction.SYMBOL -> R.string.action_symbol
        WhitelistAction.HASH_TRADITIONAL -> R.string.action_hash_traditional
        WhitelistAction.HASH_RIME_SWITCHER -> R.string.action_hash_rime_switcher
        WhitelistAction.HASH_SECOND_CANDIDATE -> R.string.action_hash_second_candidate
        WhitelistAction.HASH_THIRD_CANDIDATE -> R.string.action_hash_third_candidate
        WhitelistAction.HASH_SWITCH_SCHEME -> R.string.action_hash_switch_scheme
        WhitelistAction.HASH_LINE_START -> R.string.action_hash_line_start
        WhitelistAction.HASH_LINE_END -> R.string.action_hash_line_end
        WhitelistAction.HASH_NEWLINE -> R.string.action_hash_newline
        WhitelistAction.HASH_ENTER -> R.string.action_hash_enter
        WhitelistAction.HASH_RETYPE -> R.string.action_hash_retype
        WhitelistAction.HASH_CUT -> R.string.action_hash_cut
        WhitelistAction.HASH_COPY -> R.string.action_hash_copy
        WhitelistAction.HASH_PASTE -> R.string.action_hash_paste
        WhitelistAction.HASH_DELETE_TEXT -> R.string.action_hash_delete_text
        WhitelistAction.HASH_UNDO -> R.string.action_hash_undo
        WhitelistAction.HASH_REDO -> R.string.action_hash_redo
        WhitelistAction.HASH_VERTICAL_PAGE_UP -> R.string.action_hash_vertical_page_up
        WhitelistAction.HASH_VERTICAL_PAGE_DOWN -> R.string.action_hash_vertical_page_down
        WhitelistAction.HASH_SHOW_PHRASE_VIEW -> R.string.action_hash_show_phrase_view
        WhitelistAction.HASH_CANDIDATES_BAR_TOGGLE -> R.string.action_hash_candidates_bar_toggle
        WhitelistAction.HASH_RIME_PREV_PAGE -> R.string.action_hash_rime_prev_page
        WhitelistAction.HASH_RIME_NEXT_PAGE -> R.string.action_hash_rime_next_page
        WhitelistAction.HASH_RIME_DEPLOY -> R.string.action_hash_rime_deploy
        WhitelistAction.HASH_RIME_SYNC -> R.string.action_hash_rime_sync
        WhitelistAction.HASH_TOGGLE_EMBEDDED_INPUT -> R.string.action_hash_toggle_embedded_input
        WhitelistAction.HASH_TOGGLE_SYMBOL_BAR -> R.string.action_hash_toggle_symbol_bar
        WhitelistAction.HASH_KEYBOARD_MENU -> R.string.action_hash_keyboard_menu
        WhitelistAction.HASH_TOGGLE_COMMAND_VIEW -> R.string.action_hash_toggle_command_view
        WhitelistAction.HASH_CLEAR_CLIPBOARD -> R.string.action_hash_clear_clipboard
        WhitelistAction.HASH_SELECT_TEXT -> R.string.action_hash_select_text
        WhitelistAction.HASH_SHOW_PASTEBOARD_VIEW -> R.string.action_hash_show_pasteboard_view
        WhitelistAction.HASH_SUB_COLLECTION_PAGE_UP -> R.string.action_hash_sub_collection_page_up
        WhitelistAction.HASH_SUB_COLLECTION_PAGE_DOWN -> R.string.action_hash_sub_collection_page_down
        WhitelistAction.HASH_KEYBOARD_PERFORMANCE -> R.string.action_hash_keyboard_performance
    },
)

@Composable
internal fun customSlotLabel(slot: CustomButtonSlot): String = stringResource(
    when (slot) {
        CustomButtonSlot.TAP -> R.string.slot_tap
        CustomButtonSlot.LONG_PRESS -> R.string.slot_long_press
        CustomButtonSlot.DOUBLE_TAP -> R.string.slot_double_tap
        CustomButtonSlot.SWIPE_UP -> R.string.slot_swipe_up
        CustomButtonSlot.SWIPE_DOWN -> R.string.slot_swipe_down
        CustomButtonSlot.SWIPE_LEFT -> R.string.slot_swipe_left
        CustomButtonSlot.SWIPE_RIGHT -> R.string.slot_swipe_right
    },
)

@Composable
internal fun customKindLabel(kind: CustomDisplayKind): String = stringResource(
    when (kind) {
        CustomDisplayKind.TEXT -> R.string.kind_text
        CustomDisplayKind.EMOJI -> R.string.kind_emoji
        CustomDisplayKind.IMAGE -> R.string.kind_image
    },
)

/** 必填值动作的输入提示（其余动作无值字段）。 */
@Composable
internal fun requiredValueHint(action: WhitelistAction): String = stringResource(
    when (action) {
        WhitelistAction.COMMIT_DIRECT -> R.string.value_hint_commit
        WhitelistAction.SWITCH_SCHEMA -> R.string.value_hint_schema
        WhitelistAction.SWITCH_LAYOUT -> R.string.value_hint_layout
        else -> R.string.value_hint_generic
    },
)

internal fun newImageFileName(mime: String?, fallbackExt: String): String {
    val ext = when (mime) {
        "image/png" -> "png"
        "image/jpeg" -> "jpg"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        "image/bmp" -> "bmp"
        else -> fallbackExt.lowercase().ifEmpty { "bin" }
    }
    return "img_" + UUID.randomUUID().toString().substring(0, 8) + "." + ext
}

/**
 * 从系统选图导入一张工具栏图片（与自定义按钮同口径：5MB 上限，
 * 按 mime 定扩展名、随机文件名存入图目录）：成功返回新文件名，
 * 失败返回 null。
 */
private fun importToolbarImage(context: Context, imageDir: File, uri: Uri): String? {
    return runCatching {
        val input = context.contentResolver.openInputStream(uri)
            ?: return@runCatching null
        input.use { stream ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0L
            var overflow = false
            while (true) {
                val n = stream.read(buf)
                if (n < 0) break
                total += n
                if (total > 5L * 1024 * 1024) {
                    overflow = true
                    break
                }
                out.write(buf, 0, n)
            }
            if (overflow) return@runCatching null
            val mime = context.contentResolver.getType(uri)
            val ext = uri.lastPathSegment
                ?.substringAfterLast('.', "")
                ?.lowercase()
                .orEmpty()
            val name = newImageFileName(mime, ext)
            val file = File(imageDir, name)
            file.parentFile?.mkdirs()
            file.writeBytes(out.toByteArray())
            name
        }
    }.getOrNull()
}

/** 预设色（与外观页预设同值，工具栏页自有副本，不改外观页）。 */
private val TOOLBAR_COLOR_PRESETS: List<Pair<Int, Int?>> = listOf(
    R.string.follow to null,
    R.string.color_white to 0xFFFFFFFF.toInt(),
    R.string.color_light_gray to 0xFFEEEEEE.toInt(),
    R.string.color_dark_gray to 0xFF424242.toInt(),
    R.string.color_black to 0xFF000000.toInt(),
    R.string.color_red to 0xFFE53935.toInt(),
    R.string.color_green to 0xFF43A047.toInt(),
    R.string.color_blue to 0xFF1E88E5.toInt(),
    R.string.color_orange to 0xFFFB8C00.toInt(),
)

@Composable
private fun presetColorName(value: Int?): String {
    if (value == null) return stringResource(R.string.follow)
    val res = TOOLBAR_COLOR_PRESETS.firstOrNull { it.second == value }?.first
    return if (res != null) stringResource(res) else stringResource(R.string.color_custom)
}

/** 预设色选择对话框（跟随＋8 色；返回 null＝跟随；栏背景不含跟随项）。 */
@Composable
private fun ToolbarColorDialog(
    selected: Int?,
    includeFollow: Boolean = true,
    onSelect: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    SettingsDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.toolbar_pick_color),
        body = {
            Column {
                TOOLBAR_COLOR_PRESETS.filter { includeFollow || it.second != null }.forEach { (nameRes, argb) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { this.selected = argb == selected }
                            .clickable {
                                onSelect(argb)
                                onDismiss()
                            }
                            .padding(vertical = 12.dp),
                    ) {
                        Text(
                            text = stringResource(nameRes),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        if (argb == selected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = stringResource(R.string.toolbar_icon_selected),
                            )
                        }
                    }
                }
            }
        },
        actions = listOf(
            SettingsDialogAction(
                text = stringResource(R.string.cancel),
                onClick = onDismiss,
            ),
        ),
    )
}

/** 添加按钮对话框：新建行在首，其后池行（副标题带 Jime 原生 id），最后未进列表的自定义行。 */
@Composable
private fun ToolbarAddDialog(
    list: List<ToolbarButtonEntry>,
    customButtons: Map<String, ToolbarCustomButton>,
    onAddPool: (String) -> Unit,
    onAddCustom: (String) -> Unit,
    onNewCustom: () -> Unit,
    onDismiss: () -> Unit,
) {
    SettingsDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.toolbar_add_button),
        body = {
            Column {
                ToolbarUserStore.toolbarAddRows(list, customButtons).forEach { row ->
                    when (row) {
                        is ToolbarUserStore.ToolbarAddRow.NewCustom -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onNewCustom() }
                                .padding(vertical = 12.dp),
                        ) {
                            // 新建行：单行（与池行名·id 同行一致；说明行已并入标题省略号）。
                            Text(
                                text = stringResource(R.string.toolbar_new_custom_button) + "...",
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        is ToolbarUserStore.ToolbarAddRow.Pool -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { selected = row.added }
                                .then(
                                    if (row.added) Modifier
                                    else Modifier.clickable { onAddPool(row.id) },
                                )
                                .padding(vertical = 12.dp),
                        ) {
                            // 添加行：名·id 同行（池 id 即 Jime 原生 id）。
                            Text(
                                text = "${row.label} · ${row.id}",
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (row.added) {
                                Text(
                                    text = stringResource(R.string.toolbar_added),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        is ToolbarUserStore.ToolbarAddRow.Custom -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onAddCustom(row.id) }
                                .padding(vertical = 12.dp),
                        ) {
                            // 添加行：名·id 同行（自定义钮 id 即内部标识）。
                            Text(
                                text = if (row.isImage) {
                                    "${stringResource(R.string.toolbar_image_button)} · ${row.id}"
                                } else {
                                    "${row.display} · ${row.id}"
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        },
        actions = listOf(
            SettingsDialogAction(
                text = stringResource(R.string.cancel),
                onClick = onDismiss,
            ),
        ),
    )
}

/** 自定义按钮单个手势槽行：动作行＋必填值输入框（与页式表单同口径）。 */
@Composable
private fun ToolbarCustomSlotRow(
    slot: CustomButtonSlot,
    binding: ToolbarActionBinding?,
    namedFunctions: Map<String, NamedFunction> = emptyMap(),
    onPick: () -> Unit,
    onValueChange: (String) -> Unit,
    showDivider: Boolean = true,
) {
    NavRow(
        title = customSlotLabel(slot),
        subtitle = when {
            binding == null -> stringResource(R.string.toolbar_unspecified)
            binding.namedFunctionId != null ->
                namedFunctions[binding.namedFunctionId]?.name
                    ?: stringResource(R.string.toolbar_named_function_missing)
            binding.action.valueRule == WhitelistAction.ValueRule.REQUIRED &&
                binding.value.isNullOrBlank() -> stringResource(R.string.toolbar_value_missing)
            else -> whitelistActionLabel(binding.action)
        },
        onClick = onPick,
        showDivider = showDivider,
    )
    if (binding != null &&
        binding.action.valueRule == WhitelistAction.ValueRule.REQUIRED
    ) {
        OutlinedTextField(
            shape = MaterialTheme.shapes.medium,
            value = binding.value ?: "",
            onValueChange = onValueChange,
            label = { Text(text = requiredValueHint(binding.action)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        )
    }
}

/**
 * 动作选择对话框（自定义按钮槽位与命名功能动作列表共用）：
 * 未指定＋白名单 21 项；namedFunctions 非空时另列「命名功能」
 * 一节，选中后即绑整个组合。slot 为 null＝无槽位语境（命名
 * 功能内动作）：VOICE_INPUT 不拦（语音门控改在引用处按绑定
 * 槽位判）；namedFunctions 为 null＝不列命名功能（命名功能
 * 内不允许再引用命名功能）。
 */
@Composable
private fun ToolbarActionSelectDialog(
    title: String,
    current: ToolbarActionBinding?,
    slot: CustomButtonSlot?,
    namedFunctions: Map<String, NamedFunction>?,
    onClear: () -> Unit,
    onPick: (ToolbarActionBinding) -> Unit,
    onDismiss: () -> Unit,
) {
    SettingsDialog(
        onDismissRequest = onDismiss,
        title = title,
        body = {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { selected = current == null }
                        .clickable { onClear() }
                        .padding(vertical = 12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.toolbar_unspecified),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    if (current == null) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = stringResource(R.string.toolbar_icon_selected),
                        )
                    }
                }
                if (namedFunctions != null && namedFunctions.isNotEmpty()) {
                    ToolbarIconSectionHeader(
                        stringResource(R.string.toolbar_named_functions),
                    )
                    namedFunctions.values.forEach { fn ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { selected = current?.namedFunctionId == fn.id }
                                .clickable {
                                    onPick(
                                        ToolbarActionBinding(
                                            WhitelistAction.NONE,
                                            null,
                                            fn.id,
                                        ),
                                    )
                                }
                                .padding(vertical = 12.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = fn.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.toolbar_named_function_action_count,
                                        fn.actions.size,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (current?.namedFunctionId == fn.id) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = stringResource(R.string.toolbar_icon_selected),
                                )
                            }
                        }
                    }
                }
                WhitelistAction.entries.forEach { action ->
                    val voiceBlocked = slot != null &&
                        action == WhitelistAction.VOICE_INPUT &&
                        slot != CustomButtonSlot.LONG_PRESS
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics {
                                selected = current?.namedFunctionId == null &&
                                    current?.action == action
                            }
                            .then(
                                if (voiceBlocked) Modifier.alpha(0.5f)
                                else Modifier.clickable {
                                    onPick(ToolbarActionBinding(action, null))
                                },
                            )
                            .padding(vertical = 12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = whitelistActionLabel(action),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            if (voiceBlocked) {
                                Text(
                                    text = stringResource(R.string.toolbar_voice_long_only),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (current?.namedFunctionId == null && current?.action == action) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = stringResource(R.string.toolbar_icon_selected),
                            )
                        }
                    }
                }
            }
        },
        actions = listOf(
            SettingsDialogAction(
                text = stringResource(R.string.cancel),
                onClick = onDismiss,
            ),
        ),
    )
}

/** 新建／编辑自定义按钮对话框：基本＋点击＋外观＋更多手势与尺寸（默认收起）。 */
@Composable
private fun ToolbarCustomFormDialog(
    existing: ToolbarCustomButton?,
    imageDir: File,
    namedFunctions: Map<String, NamedFunction> = emptyMap(),
    onSave: (ToolbarCustomButton, Boolean) -> Unit,
    onDelete: (ToolbarCustomButton) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var kind by remember { mutableStateOf(existing?.kind ?: CustomDisplayKind.TEXT) }
    var display by remember { mutableStateOf(existing?.display ?: "") }
    var imageFile by remember { mutableStateOf(existing?.imageFile) }
    var iconSize by remember {
        mutableStateOf((existing?.iconSizeDp ?: ToolbarUserStore.DEFAULT_ICON_DP).toFloat())
    }
    var width by remember {
        mutableStateOf((existing?.widthDp ?: ToolbarUserStore.DEFAULT_WIDTH_DP).toFloat())
    }
    var backgroundArgb by remember { mutableStateOf(existing?.backgroundArgb) }
    var fontSizeSp by remember { mutableStateOf(existing?.fontSizeSp) }
    var borderArgb by remember { mutableStateOf(existing?.borderArgb) }
    var borderWidthDp by remember { mutableStateOf(existing?.borderWidthDp ?: 0f) }
    var pressedArgb by remember { mutableStateOf(existing?.pressedArgb) }
    var bindings by remember { mutableStateOf(existing?.bindings ?: emptyMap()) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var imageError by remember { mutableStateOf(false) }
    var actionSlot by remember { mutableStateOf<CustomButtonSlot?>(null) }
    var colorDialog by remember { mutableStateOf(false) }
    var borderColorDialog by remember { mutableStateOf(false) }
    var pressedColorDialog by remember { mutableStateOf(false) }
    var appearanceDialog by remember { mutableStateOf(false) }
    var showKindDialog by remember { mutableStateOf(false) }
    var moreExpanded by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        imageError = false
        val imported = importToolbarImage(context, imageDir, uri)
        if (imported != null) {
            val old = imageFile
            if (old != null && old != imported) {
                runCatching { File(imageDir, old).delete() }
            }
            imageFile = imported
            kind = CustomDisplayKind.IMAGE
        } else {
            imageError = true
        }
    }

    SettingsDialog(
        onDismissRequest = onDismiss,
        title = if (existing == null) {
            stringResource(R.string.toolbar_new_custom_button)
        } else {
            stringResource(
                R.string.toolbar_edit_named,
                if (existing.kind == CustomDisplayKind.IMAGE) {
                    stringResource(R.string.toolbar_image_button)
                } else {
                    existing.display
                },
            )
        },
        body = {
            Column {
                NavRow(
                    title = stringResource(R.string.ui_toolbar_display_kind_desc),
                    subtitle = customKindLabel(kind),
                    onClick = { showKindDialog = true },
                    showDivider = false,
                )
                if (kind != CustomDisplayKind.IMAGE) {
                    OutlinedTextField(
                        shape = MaterialTheme.shapes.medium,
                        value = display,
                        onValueChange = { display = it },
                        label = {
                            Text(
                                text = if (kind == CustomDisplayKind.EMOJI) {
                                    stringResource(R.string.toolbar_display_emoji)
                                } else {
                                    stringResource(R.string.toolbar_display_text)
                                },
                            )
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                    )
                } else {
                    Button(
                        onClick = { imagePicker.launch(arrayOf("image/*")) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                    ) {
                        Text(
                            text = if (imageFile != null) {
                                stringResource(R.string.toolbar_image_picked, imageFile!!)
                            } else {
                                stringResource(R.string.toolbar_pick_image)
                            },
                        )
                    }
                    if (imageError) {
                        Text(
                            text = stringResource(R.string.toolbar_image_error),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
                SliderRow(
                    title = stringResource(R.string.toolbar_icon_size),
                    value = iconSize,
                    defaultValue = 24f,
                    valueLabel = stringResource(R.string.toolbar_dp_value, iconSize.toInt()),
                    range = ToolbarUserStore.MIN_ICON_DP.toFloat()..ToolbarUserStore.MAX_ICON_DP.toFloat(),
                    onValueChange = { iconSize = it },
                    showDivider = false,
                )
                ToolbarCustomSlotRow(
                    slot = CustomButtonSlot.TAP,
                    binding = bindings[CustomButtonSlot.TAP],
                    namedFunctions = namedFunctions,
                    onPick = { actionSlot = CustomButtonSlot.TAP },
                    onValueChange = { value ->
                        bindings[CustomButtonSlot.TAP]?.let { current ->
                            bindings = bindings + (CustomButtonSlot.TAP to current.copy(value = value))
                        }
                    },
                    showDivider = false,
                )
                NavRow(
                    title = stringResource(R.string.toolbar_button_appearance),
                    subtitle = presetColorName(backgroundArgb),
                    onClick = { appearanceDialog = true },
                    showDivider = false,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { moreExpanded = !moreExpanded }
                        .padding(vertical = 12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.toolbar_more_gestures_size),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = stringResource(
                            if (moreExpanded) R.string.ui_toolbar_collapse_desc
                            else R.string.ui_toolbar_expand_desc,
                        ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(if (moreExpanded) 90f else 0f),
                    )
                }
                if (moreExpanded) {
                    SliderRow(
                        title = stringResource(R.string.toolbar_button_width),
                        value = width,
                        defaultValue = 48f,
                        valueLabel = stringResource(R.string.toolbar_dp_value, width.toInt()),
                        range = ToolbarUserStore.MIN_WIDTH_DP.toFloat()..ToolbarUserStore.MAX_WIDTH_DP.toFloat(),
                        onValueChange = { width = it },
                        showDivider = false,
                    )
                    listOf(
                        CustomButtonSlot.LONG_PRESS,
                        CustomButtonSlot.DOUBLE_TAP,
                        CustomButtonSlot.SWIPE_UP,
                        CustomButtonSlot.SWIPE_DOWN,
                        CustomButtonSlot.SWIPE_LEFT,
                        CustomButtonSlot.SWIPE_RIGHT,
                    ).forEach { slot ->
                        ToolbarCustomSlotRow(
                            slot = slot,
                            binding = bindings[slot],
                            namedFunctions = namedFunctions,
                            onPick = { actionSlot = slot },
                            onValueChange = { value ->
                                bindings[slot]?.let { current ->
                                    bindings = bindings + (slot to current.copy(value = value))
                                }
                            },
                            showDivider = false,
                        )
                    }
                }
                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                if (existing != null) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { confirmDelete = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.toolbar_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        actions = listOf(
            SettingsDialogAction(
                text = stringResource(R.string.cancel),
                onClick = onDismiss,
            ),
            SettingsDialogAction(
                text = stringResource(R.string.toolbar_save),
                onClick = {
                    val id = existing?.id ?: ToolbarUserStore.newCustomButtonId()
                    val (def, problems) = ToolbarUserStore.buildCustomButton(
                        id = id,
                        kind = kind,
                        display = display,
                        imageFile = imageFile,
                        iconSizeDp = iconSize.toInt(),
                        widthDp = width.toInt(),
                        backgroundArgb = backgroundArgb,
                        fontSizeSp = fontSizeSp,
                        borderArgb = borderArgb,
                        borderWidthDp = borderWidthDp,
                        pressedArgb = pressedArgb,
                        bindings = bindings,
                    )
                    if (def != null) {
                        errorText = null
                        onSave(def, existing == null)
                    } else {
                        errorText = problems.joinToString("；")
                    }
                },
            ),
        ),
    )
    if (showKindDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.ui_toolbar_display_kind_desc),
            options = CustomDisplayKind.entries.map { customKindLabel(it) },
            selectedIndex = kind.ordinal,
            onSelect = {
                kind = CustomDisplayKind.entries[it]
                showKindDialog = false
            },
            onDismiss = { showKindDialog = false },
        )
    }
    // 按钮外观子对话框：控件直写表单态（与颜色对话框同口径），完成即关闭，
    // 真正保存仍由主表单的保存按钮完成。
    if (appearanceDialog) {
        SettingsDialog(
            onDismissRequest = { appearanceDialog = false },
            title = stringResource(R.string.toolbar_button_appearance),
            body = {
                Column {
                    SwitchRow(
                        title = stringResource(R.string.toolbar_font_follow_icon),
                        subtitle = stringResource(R.string.ui_toolbar_font_follow_icon_desc),
                        checked = fontSizeSp == null,
                        onCheckedChange = { follow ->
                            fontSizeSp = if (follow) null else ToolbarUserStore.DEFAULT_FONT_SP
                        },
                        showDivider = false,
                    )
                    val fontSp = fontSizeSp
                    if (fontSp != null) {
                        SliderRow(
                            title = stringResource(R.string.toolbar_font_size),
                            value = fontSp,
                            defaultValue = 14f,
                            valueLabel = stringResource(R.string.toolbar_sp_value, fontSp.toInt()),
                            range = ToolbarUserStore.MIN_FONT_SP..ToolbarUserStore.MAX_FONT_SP,
                            onValueChange = { fontSizeSp = it },
                            showDivider = false,
                        )
                    }
                    NavRow(
                        title = stringResource(R.string.toolbar_button_background),
                        subtitle = presetColorName(backgroundArgb),
                        onClick = { colorDialog = true },
                        showDivider = false,
                    )
                    SliderRow(
                        title = stringResource(R.string.toolbar_border_width),
                        value = borderWidthDp,
                        defaultValue = 0f,
                        valueLabel = stringResource(R.string.toolbar_dp_value, borderWidthDp.toInt()),
                        range = ToolbarUserStore.MIN_BORDER_DP..ToolbarUserStore.MAX_BORDER_DP,
                        onValueChange = { v ->
                            borderWidthDp = v
                            if (v > 0f && borderArgb == null) {
                                borderArgb = ToolbarUserStore.DEFAULT_BORDER_ARGB
                            }
                        },
                        showDivider = false,
                    )
                    NavRow(
                        title = stringResource(R.string.toolbar_button_border_color),
                        subtitle = borderArgb?.let { presetColorName(it) }
                            ?: stringResource(R.string.toolbar_border_none),
                        onClick = { borderColorDialog = true },
                        showDivider = false,
                    )
                    NavRow(
                        title = stringResource(R.string.toolbar_pressed_color),
                        subtitle = pressedArgb?.let { presetColorName(it) }
                            ?: stringResource(R.string.toolbar_pressed_default),
                        onClick = { pressedColorDialog = true },
                        showDivider = false,
                    )
                }
            },
            actions = listOf(
                SettingsDialogAction(
                    text = stringResource(R.string.toolbar_done),
                    onClick = { appearanceDialog = false },
                ),
            ),
        )
    }
    if (colorDialog) {
        ToolbarColorDialog(
            selected = backgroundArgb,
            onSelect = { backgroundArgb = it },
            onDismiss = { colorDialog = false },
        )
    }
    if (borderColorDialog) {
        ToolbarColorDialog(
            selected = borderArgb,
            includeFollow = false,
            onSelect = { borderArgb = it },
            onDismiss = { borderColorDialog = false },
        )
    }
    if (pressedColorDialog) {
        ToolbarColorDialog(
            selected = pressedArgb,
            onSelect = { pressedArgb = it },
            onDismiss = { pressedColorDialog = false },
        )
    }
    val slot = actionSlot
    if (slot != null) {
        ToolbarActionSelectDialog(
            title = stringResource(R.string.toolbar_pick_action, customSlotLabel(slot)),
            current = bindings[slot],
            slot = slot,
            namedFunctions = namedFunctions,
            onClear = {
                bindings = bindings - slot
                actionSlot = null
            },
            onPick = { picked ->
                bindings = bindings + (slot to picked)
                actionSlot = null
            },
            onDismiss = { actionSlot = null },
        )
    }
    if (confirmDelete && existing != null) {
        SettingsDialog(
            onDismissRequest = { confirmDelete = false },
            title = stringResource(R.string.toolbar_delete_custom_title),
            description = stringResource(R.string.toolbar_delete_custom_note),
            actions = listOf(
                SettingsDialogAction(
                    text = stringResource(R.string.cancel),
                    onClick = { confirmDelete = false },
                ),
                SettingsDialogAction(
                    text = stringResource(R.string.toolbar_delete),
                    color = MaterialTheme.colorScheme.error,
                    onClick = {
                        confirmDelete = false
                        onDelete(existing)
                    },
                ),
            ),
        )
    }
}
