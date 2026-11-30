// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.input.panel.toolbar

import com.jobeen.ime.input.keyboard.key.KeyboardAction
import com.jobeen.ime.input.panel.PanelAction
import com.jobeen.ime.skin.model.SkinAction
import com.jobeen.ime.skin.model.WhitelistAction
import com.jobeen.ime.skin.runtime.KeyActionMapping
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * App 内工具栏编辑的用户级覆盖层（2026-10-29 工具栏编辑轮）。
 *
 * 分层（已决）：用户编辑 ＞ 皮肤工具栏 ＞ 出厂默认。用户编辑默认按
 * 皮肤 id 分键存储（换皮肤不串台，回切恢复）；皮肤未定义处（无用户
 * 编辑且皮肤无工具栏）用出厂默认五项。
 *
 * 存储形态：单文件 `toolbar_user.json`（应用私有目录），不碰皮肤文件
 * （皮肤文件永不改动）；图片（自定义按钮图、自定义工具栏背景图）存
 * `toolbar_images/` 下，文件内只记 basename（禁路径穿越）。
 * 本文件纯逻辑＋文件读写，不碰 Android 框架（Context 只在调用方
 * 取 filesDir 时出现），可直接单测；损坏文件视为无用户配置并上报
 * corrupt 标志（调用方记日志，只记异常类名，绝不记文件内容）。
 *
 * 空表语义：某皮肤的按钮列为空（删光或全停用）＝无覆盖，回落皮肤／
 * 默认，工具栏永不因删光而空白；悬空引用（池外 id、已删自定义钮／
 * 栏）逐项跳过，不拖垮整列。
 */

/** 自定义按钮手势槽（7 槽：点按／长按／双击／四向滑动；双击是槽位不是新动作）。 */
enum class CustomButtonSlot(val jsonName: String) {
    TAP("tap"),
    LONG_PRESS("longPress"),
    DOUBLE_TAP("doubleTap"),
    SWIPE_UP("swipeUp"),
    SWIPE_DOWN("swipeDown"),
    SWIPE_LEFT("swipeLeft"),
    SWIPE_RIGHT("swipeRight"),
}

/** 自定义按钮显示形态：文字／表情／图片（图片走应用私有图目录）。 */
enum class CustomDisplayKind(val jsonName: String) {
    TEXT("text"),
    EMOJI("emoji"),
    IMAGE("image"),
}

/** 动作绑定：21 项白名单动作＋可选值（值规则沿用白名单本身）。 */
data class ToolbarActionBinding(
    val action: WhitelistAction,
    val value: String? = null,
    /**
     * 命名功能引用（S9）：非 null 时该绑定即整个命名功能组合，
     * [action] 仅为占位（归一化为 NONE）、[value] 置空；执行层
     * 经 [ToolbarUserStore.expandNamedBinding] 展开成 Combine。
     * 命名功能内不允许再引用命名功能（[validateBinding] 层拦）。
     */
    val namedFunctionId: String? = null,
)

/**
 * 命名功能（S9）：一组白名单动作的命名组合（id 形如 `named:<8 位 hex>`）。
 * 执行时逐项转 `SkinAction.Command(...)` 再包成 `SkinAction.Combine`。
 */
data class NamedFunction(
    val id: String,
    val name: String,
    val actions: List<ToolbarActionBinding>,
)

/** 自定义按钮定义（id 形如 `custom:<8 位 hex>`）。 */
data class ToolbarCustomButton(
    val id: String,
    val kind: CustomDisplayKind,
    val display: String,
    val imageFile: String?,
    val iconSizeDp: Int,
    val widthDp: Int,
    val backgroundArgb: Int?,
    val bindings: Map<CustomButtonSlot, ToolbarActionBinding>,
    /** 字号（sp）：null＝跟随图标大小（旧文件与旧行为一致）。 */
    val fontSizeSp: Float? = null,
    /** 边框颜色：null＝无边框。 */
    val borderArgb: Int? = null,
    /** 边框粗细（dp）：0＝无边框。 */
    val borderWidthDp: Float = 0f,
    /** 按下颜色：null＝默认按压涟漪（旧行为）。 */
    val pressedArgb: Int? = null,
) {
    /** 渲染字号：自定义字号优先，否则跟随图标大小。 */
    fun effectiveTextSizeDp(): Float = fontSizeSp ?: iconSizeDp.toFloat()
}

/** 自定义工具栏背景：纯色／透明／图片（三选，见 brief §5）。 */
sealed interface ToolbarBackground {
    data class Color(val argb: Int) : ToolbarBackground
    data object Transparent : ToolbarBackground
    data class Image(val file: String) : ToolbarBackground
}

/** 自定义工具栏配置（id 形如 `toolbar:<8 位 hex>`）。 */
data class ToolbarCustomConfig(
    val id: String,
    val name: String,
    val buttons: List<ToolbarButtonEntry>,
    val background: ToolbarBackground,
    /** 按按钮的图标覆盖（键＝按钮 ref，值＝图标标识；见 [ToolbarUserStore.IMAGE_ICON_PREFIX]）。 */
    val iconOverrides: Map<String, String> = emptyMap(),
)

/** 按钮列一项：引用串（池 id 或 `custom:<id>`）＋启用开关。 */
data class ToolbarButtonEntry(
    val ref: String,
    val enabled: Boolean = true,
)

/** 某皮肤的用户态：按钮列＋生效中的自定义栏（null＝用按钮列）。 */
data class ToolbarSkinState(
    val buttons: List<ToolbarButtonEntry> = emptyList(),
    val activeToolbarId: String? = null,
    /** 按按钮的图标覆盖（键＝按钮 ref，值＝图标标识；见 [ToolbarUserStore.IMAGE_ICON_PREFIX]）。 */
    val iconOverrides: Map<String, String> = emptyMap(),
)

/** 用户工具栏全量数据（文件根）。hideToolbar 为全局开关（不分皮肤）：开＝不渲染工具栏区。 */
data class ToolbarUserData(
    val version: Long = 1L,
    val skins: Map<String, ToolbarSkinState> = emptyMap(),
    val customButtons: Map<String, ToolbarCustomButton> = emptyMap(),
    val customToolbars: Map<String, ToolbarCustomConfig> = emptyMap(),
    val hideToolbar: Boolean = false,
    /** 命名功能表（S9）：键＝命名功能 id，槽位绑定经 id 引用组合。 */
    val namedFunctions: Map<String, NamedFunction> = emptyMap(),
)

/** 生效按钮（渲染层消费）：池钮＝ PanelAction，自定义钮＝定义原样。 */
sealed interface EffectiveToolbarButton {
    data class Pool(val id: String, val action: PanelAction) : EffectiveToolbarButton
    data class Custom(val def: ToolbarCustomButton) : EffectiveToolbarButton
}

/** 生效工具栏：按钮列（仅启用项）＋背景（null＝常规栏背景）。 */
data class EffectiveToolbar(
    val buttons: List<EffectiveToolbarButton>,
    val background: ToolbarBackground?,
    /** 按按钮的图标覆盖（键＝按钮 ref；渲染层只取列内池钮的项，悬空项自然忽略）。 */
    val iconOverrides: Map<String, String> = emptyMap(),
)

object ToolbarUserStore {
    const val FILE_NAME = "toolbar_user.json"
    const val IMAGE_DIR = "toolbar_images"

    /**
     * 图标覆盖值里的上传图片前缀：值 `image:<basename>` 表示
     * 用 `toolbar_images/` 下该文件作图标；其余值是内置资产 id
     * 或 Material Symbols 名（渲染层 drawableForIconId 解析）。
     */
    const val IMAGE_ICON_PREFIX = "image:"

    /** 校验一条图标覆盖值：非空；上传图片须是合法 basename（禁路径穿越）。 */
    fun isValidIconOverride(value: String): Boolean {
        if (value.isBlank()) return false
        if (value.startsWith(IMAGE_ICON_PREFIX)) {
            return sanitizeImageFile(value.removePrefix(IMAGE_ICON_PREFIX)) != null
        }
        return true
    }

    /** 无皮肤生效时的分键（内置主题态）。 */
    const val BUILTIN_SKIN_KEY = "builtin"

    const val MAX_BUTTONS = ToolbarConfig.MAX_ITEMS

    const val MIN_ICON_DP = 16
    const val MAX_ICON_DP = 48
    const val DEFAULT_ICON_DP = 24
    const val MIN_WIDTH_DP = 24
    const val MAX_WIDTH_DP = 160
    const val DEFAULT_WIDTH_DP = 48

    const val MIN_FONT_SP = 10f
    const val MAX_FONT_SP = 32f
    const val DEFAULT_FONT_SP = 14f
    const val MIN_BORDER_DP = 0f
    const val MAX_BORDER_DP = 4f
    /** 首次拉起边框粗细时未选颜色的默认边框色（中性灰）。 */
    const val DEFAULT_BORDER_ARGB = 0xFF9E9E9E.toInt()

    fun newCustomButtonId(): String = "custom:" + UUID.randomUUID().toString().substring(0, 8)
    fun newCustomToolbarId(): String = "toolbar:" + UUID.randomUUID().toString().substring(0, 8)
    fun newNamedFunctionId(): String = "named:" + UUID.randomUUID().toString().substring(0, 8)

    fun isCustomRef(ref: String): Boolean = ref.startsWith("custom:")
    fun isNamedRef(id: String): Boolean = id.startsWith("named:")

    /**
     * 图片文件名消毒：只接受 basename（禁 `/`、`\`、`..`、空串），
     * 其余一律拒绝（返回 null），防路径穿越写出私有目录。
     */
    fun sanitizeImageFile(name: String?): String? {
        if (name.isNullOrBlank()) return null
        if (name.contains('/') || name.contains('\\') || name.contains("..")) return null
        return name
    }

    /**
     * 校验一条动作绑定：返回问题串，null＝合法（值按规则归一化后返回绑定）。
     * slot 为 null＝无槽位语境（命名功能内动作列表）：不判 VOICE_INPUT
     * 的仅长按槽规则，语音门控改在引用处（[expandNamedBinding]）按
     * 绑定槽位判；allowNamedRef＝false 时命名引用即非法（命名功能内
     * 不允许再引用命名功能；Combine 嵌套是执行层能力，不是命名层能力）。
     */
    fun validateBinding(
        slot: CustomButtonSlot?,
        binding: ToolbarActionBinding,
        allowNamedRef: Boolean = true,
    ): Pair<ToolbarActionBinding?, String?> {
        if (binding.namedFunctionId != null) {
            if (!allowNamedRef) {
                return null to "命名功能内不允许再引用命名功能"
            }
            // 命名引用：动作为占位、值置空；目标存在性在展开期判
            // （悬空引用逐项跳过，不拖垮整列）。
            return binding.copy(action = WhitelistAction.NONE, value = null) to null
        }
        val action = binding.action
        if (slot != null && action == WhitelistAction.VOICE_INPUT && slot != CustomButtonSlot.LONG_PRESS) {
            return null to "voice_input 仅长按"
        }
        return when (action.valueRule) {
            WhitelistAction.ValueRule.REQUIRED -> {
                if (binding.value.isNullOrBlank()) {
                    null to "${action.formatName} 需要值"
                } else {
                    binding.copy(value = binding.value.trim()) to null
                }
            }
            WhitelistAction.ValueRule.FORBIDDEN -> binding.copy(value = null) to null
        }
    }

    /** 校验自定义按钮定义：返回问题表（空＝合法）。 */
    fun validateCustomButton(def: ToolbarCustomButton): List<String> {
        val problems = mutableListOf<String>()
        if (!def.id.startsWith("custom:") || def.id.length <= "custom:".length) {
            problems += "id 非法"
        }
        when (def.kind) {
            CustomDisplayKind.TEXT, CustomDisplayKind.EMOJI -> {
                if (def.display.isBlank()) problems += "显示文字为空"
            }
            CustomDisplayKind.IMAGE -> {
                if (sanitizeImageFile(def.imageFile) == null) problems += "图片文件非法"
            }
        }
        if (def.iconSizeDp !in MIN_ICON_DP..MAX_ICON_DP) problems += "图标大小超范围"
        if (def.widthDp !in MIN_WIDTH_DP..MAX_WIDTH_DP) problems += "按钮宽度超范围"
        def.fontSizeSp?.let { if (it !in MIN_FONT_SP..MAX_FONT_SP) problems += "字号超范围" }
        if (def.borderWidthDp !in MIN_BORDER_DP..MAX_BORDER_DP) problems += "边框粗细超范围"
        for ((slot, binding) in def.bindings) {
            validateBinding(slot, binding).second?.let { problems += it }
        }
        return problems
    }

    /**
     * 表单→定义：归一化绑定（值去空白、非法绑定剔除并记问题）＋整定义校验。
     * 问题非空时返回 null 定义（调用方只展示问题，不保存）；图片／文字互斥
     * 与页式表单同口径（图片钮 display 置空、非图片钮 imageFile 置空）。
     */
    fun buildCustomButton(
        id: String,
        kind: CustomDisplayKind,
        display: String,
        imageFile: String?,
        iconSizeDp: Int,
        widthDp: Int,
        backgroundArgb: Int?,
        fontSizeSp: Float?,
        borderArgb: Int?,
        borderWidthDp: Float,
        pressedArgb: Int?,
        bindings: Map<CustomButtonSlot, ToolbarActionBinding>,
    ): Pair<ToolbarCustomButton?, List<String>> {
        val normalized = mutableMapOf<CustomButtonSlot, ToolbarActionBinding>()
        val problems = mutableListOf<String>()
        for ((slot, binding) in bindings) {
            val (clean, problem) = validateBinding(slot, binding)
            if (problem != null) problems += problem
            if (clean != null) normalized[slot] = clean
        }
        val def = ToolbarCustomButton(
            id = id,
            kind = kind,
            display = if (kind == CustomDisplayKind.IMAGE) "" else display,
            imageFile = if (kind == CustomDisplayKind.IMAGE) imageFile else null,
            iconSizeDp = iconSizeDp,
            widthDp = widthDp,
            backgroundArgb = backgroundArgb,
            fontSizeSp = fontSizeSp,
            borderArgb = borderArgb,
            borderWidthDp = borderWidthDp,
            pressedArgb = pressedArgb,
            bindings = normalized,
        )
        problems += validateCustomButton(def)
        return if (problems.isEmpty()) def to emptyList() else null to problems
    }

    /** 校验命名功能定义：返回问题表（空＝合法）。名须唯一（all 内除自身外重名即非法）。 */
    fun validateNamedFunction(
        fn: NamedFunction,
        all: Map<String, NamedFunction> = emptyMap(),
    ): List<String> {
        val problems = mutableListOf<String>()
        if (!fn.id.startsWith("named:") || fn.id.length <= "named:".length) {
            problems += "id 非法"
        }
        if (fn.name.isBlank()) problems += "名称为空"
        if (all.any { (otherId, other) -> otherId != fn.id && other.name == fn.name }) {
            problems += "名称重复"
        }
        if (fn.actions.isEmpty()) problems += "至少要有一个动作"
        for (binding in fn.actions) {
            validateBinding(null, binding, allowNamedRef = false).second?.let {
                problems += it
            }
        }
        return problems
    }

    /**
     * 表单→定义：归一化列表内每一项（值去空白、非法动作剔除并记问题、
     * 命名引用拦截）＋整定义校验。问题非空时返回 null 定义（调用方
     * 只展示问题，不保存、不静默覆盖重名项）。
     */
    fun buildNamedFunction(
        id: String,
        name: String,
        actions: List<ToolbarActionBinding>,
        all: Map<String, NamedFunction> = emptyMap(),
    ): Pair<NamedFunction?, List<String>> {
        val normalized = mutableListOf<ToolbarActionBinding>()
        val problems = mutableListOf<String>()
        for (binding in actions) {
            val (clean, problem) = validateBinding(null, binding, allowNamedRef = false)
            if (problem != null) problems += problem
            if (clean != null) normalized += clean
        }
        val fn = NamedFunction(id = id, name = name.trim(), actions = normalized)
        problems += validateNamedFunction(fn, all)
        return if (problems.isEmpty()) fn to emptyList() else null to problems
    }

    /**
     * 命名展开（纯函数）：槽位上的命名引用 → 运行时组合动作；
     * null＝非命名引用（调用方走单动作路）或该引用不可执行
     * （目标已删＝悬空引用，逐项跳过；组合含 VOICE_INPUT 而
     * 槽位非长按，沿用仅长按槽规则）。内层逐项转运行时动作，
     * 转译失败／内层命名引用（存量脏数据防御）逐项丢弃；全丢
     * 即空组合，同样返回 null，不发空 Combine。
     */
    fun expandNamedBinding(
        slot: CustomButtonSlot,
        binding: ToolbarActionBinding,
        namedFunctions: Map<String, NamedFunction>,
    ): KeyboardAction? {
        val id = binding.namedFunctionId ?: return null
        val fn = namedFunctions[id] ?: return null
        if (slot != CustomButtonSlot.LONG_PRESS &&
            fn.actions.any { it.action == WhitelistAction.VOICE_INPUT }
        ) {
            return null
        }
        val runtime = fn.actions.mapNotNull { inner ->
            if (inner.namedFunctionId != null) return@mapNotNull null
            runCatching {
                KeyActionMapping.toRuntime(SkinAction.Command(inner.action, inner.value))
            }.getOrNull()
        }
        if (runtime.isEmpty()) return null
        return KeyboardAction.CombineAction(runtime)
    }

    /** 添加对话框行：新建行在首，其后池行（已添加标灰），最后未进列表的自定义行。 */
    sealed interface ToolbarAddRow {
        data object NewCustom : ToolbarAddRow
        data class Pool(val id: String, val label: String, val added: Boolean) : ToolbarAddRow
        data class Custom(val id: String, val display: String, val isImage: Boolean) : ToolbarAddRow
    }

    fun toolbarAddRows(
        list: List<ToolbarButtonEntry>,
        customButtons: Map<String, ToolbarCustomButton>,
    ): List<ToolbarAddRow> {
        val inList = list.map { it.ref }.toSet()
        val rows = mutableListOf<ToolbarAddRow>(ToolbarAddRow.NewCustom)
        ToolbarConfig.POOL.forEach { item ->
            rows += ToolbarAddRow.Pool(item.id, item.label, item.id in inList)
        }
        customButtons.values.filter { it.id !in inList }.forEach { def ->
            rows += ToolbarAddRow.Custom(def.id, def.display, def.kind == CustomDisplayKind.IMAGE)
        }
        return rows
    }

    /** 校验按钮列：上限 9、池 id 须在池内、池 id 不重复（自定义引用不判重，由定义表保证）。 */
    fun validateButtons(
        buttons: List<ToolbarButtonEntry>,
        customButtons: Map<String, ToolbarCustomButton>,
    ): List<String> {
        val problems = mutableListOf<String>()
        if (buttons.size > MAX_BUTTONS) problems += "按钮超上限 $MAX_BUTTONS"
        val seenPool = mutableSetOf<String>()
        for (entry in buttons) {
            if (isCustomRef(entry.ref)) {
                if (entry.ref !in customButtons) problems += "自定义钮缺失：${entry.ref}"
            } else {
                if (ToolbarConfig.item(entry.ref) == null) problems += "未知池按钮：${entry.ref}"
                if (!seenPool.add(entry.ref)) problems += "池按钮重复：${entry.ref}"
            }
        }
        return problems
    }

    /** 校验自定义栏：名非空、按钮列合法。 */
    fun validateCustomToolbar(
        config: ToolbarCustomConfig,
        customButtons: Map<String, ToolbarCustomButton>,
    ): List<String> {
        val problems = mutableListOf<String>()
        if (config.name.isBlank()) problems += "栏名为空"
        if (config.background is ToolbarBackground.Image &&
            sanitizeImageFile(config.background.file) == null
        ) {
            problems += "背景图片文件非法"
        }
        problems += validateButtons(config.buttons, customButtons)
        return problems
    }

    /**
     * 抉择（纯函数）：某皮肤的用户生效工具栏；null＝该皮肤无用户配置
     * （调用方回落皮肤／默认）。悬空引用逐项跳过；栏悬空、列空、
     * 全停用皆视为无配置。
     */
    fun resolve(skinId: String, data: ToolbarUserData): EffectiveToolbar? {
        val state = data.skins[skinId] ?: return null
        val activeId = state.activeToolbarId
        if (activeId != null) {
            val config = data.customToolbars[activeId] ?: return null
            val buttons = resolveEntries(config.buttons, data)
            if (buttons.isEmpty()) return null
            return EffectiveToolbar(buttons, config.background, config.iconOverrides)
        }
        if (state.buttons.isEmpty()) return null
        val buttons = resolveEntries(state.buttons, data)
        if (buttons.isEmpty()) return null
        return EffectiveToolbar(buttons, null, state.iconOverrides)
    }

    /**
     * 编辑起步列（纯函数）：皮肤工具栏已定义时取其钮 id（仅池内项，
     * 与渲染层 ToolbarSkinResolution 的 mapNotNull 口径一致）；
     * 未定义时取默认（出厂默认 5 项）。调用方只在用户列为空时用
     * 它作编辑草稿；草稿本身不写盘（见 [shouldPersistEdit]）。
     */
    fun seedEntries(skinButtonIds: List<String>?): List<ToolbarButtonEntry> =
        if (skinButtonIds != null) {
            skinButtonIds.mapNotNull { id ->
                ToolbarConfig.item(id)?.let { ToolbarButtonEntry(id) }
            }
        } else {
            ToolbarConfig.DEFAULT_IDS.map { ToolbarButtonEntry(it) }
        }

    /**
     * 主页“当前”计数（纯函数，与键盘实际渲染列同一口径）：
     * 计 [resolve] 抉择出的生效列长——自定义栏生效计其可渲染项，
     * 否则用户列；用户层无配置（列空／全停用／全悬空）时 [resolve]
     * 返回 null，渲染回落皮肤／默认，本函数同样回落：皮肤栏已定义
     * 计池内映射项（与 ToolbarSkinResolution 同口径），未定义计
     * 出厂默认 5 项。主页计数恒等于键盘实际渲染的中央区按钮数。
     *
     * 旧口径（2026-11-02 修）只修了“用户列空”一支：用户列非空
     * 即计其启用项——全停用时计 0 而渲染回落默认 5 项，自定义栏
     * 全停用／栏 id 悬空时同理错位；悬空引用亦未剔除。本口径以
     * resolve 为唯一来源，上述情形全部与渲染一致。
     */
    fun mainPageCount(
        skinId: String,
        data: ToolbarUserData,
        skinButtonIds: List<String>?,
    ): Int {
        val resolved = resolve(skinId, data)
        if (resolved != null) return resolved.buttons.size
        return if (skinButtonIds != null) {
            skinButtonIds.count { ToolbarConfig.item(it) != null }
        } else {
            ToolbarConfig.DEFAULT_IDS.size
        }
    }

    /**
     * 列表行计数（纯函数，与 .19 主页计数同一 resolve() 口径）：
     * 计该自定义栏可渲染项（启用且引用可解，与渲染层逐项跳过同
     * 口径）；非使用栏全停用／全悬空时计 0；使用中栏生效列为空
     * 时渲染回落皮肤／默认，计回落列数（与 mainPageCount 同口
     * 径），不再显示 0。
     */
    fun listRowCount(
        skinId: String,
        data: ToolbarUserData,
        skinButtonIds: List<String>?,
        config: ToolbarCustomConfig,
        isActive: Boolean,
    ): Int {
        val effective = resolveEntries(config.buttons, data).size
        if (effective > 0) return effective
        if (!isActive) return 0
        return mainPageCount(skinId, data, skinButtonIds)
    }

    /**
     * 编辑草稿写盘门控（纯函数）：非起步情形（seed == null）恒写盘；
     * 起步情形仅草稿与起步列不同时写盘——光打开看看不改动时草稿
     * 等于起步列，不写盘，用户列保持空、回落语义不变。
     */
    fun shouldPersistEdit(
        seed: List<ToolbarButtonEntry>?,
        draft: List<ToolbarButtonEntry>,
    ): Boolean = seed == null || draft != seed

    private fun resolveEntries(
        entries: List<ToolbarButtonEntry>,
        data: ToolbarUserData,
    ): List<EffectiveToolbarButton> {
        val out = mutableListOf<EffectiveToolbarButton>()
        for (entry in entries) {
            if (!entry.enabled) continue
            if (isCustomRef(entry.ref)) {
                val def = data.customButtons[entry.ref] ?: continue
                out += EffectiveToolbarButton.Custom(def)
            } else {
                val item = ToolbarConfig.item(entry.ref) ?: continue
                out += EffectiveToolbarButton.Pool(entry.ref, item.action)
            }
        }
        return out
    }

    // ---- JSON 编解码（手动，与皮肤 JsonObject 风格一致；未知字段容忍） ----

    fun toJson(data: ToolbarUserData): JsonObject = buildJsonObject {
        put("version", JsonPrimitive(data.version))
        put("hideToolbar", JsonPrimitive(data.hideToolbar))
        put("skins", buildJsonObject {
            for ((skinId, state) in data.skins) {
                put(skinId, buildJsonObject {
                    put("buttons", JsonArray(state.buttons.map { entry ->
                        buildJsonObject {
                            put("ref", JsonPrimitive(entry.ref))
                            put("enabled", JsonPrimitive(entry.enabled))
                        }
                    }))
                    state.activeToolbarId?.let { put("activeToolbarId", JsonPrimitive(it)) }
                    if (state.iconOverrides.isNotEmpty()) {
                        put("iconOverrides", buildJsonObject {
                            for ((ref, iconId) in state.iconOverrides) {
                                put(ref, JsonPrimitive(iconId))
                            }
                        })
                    }
                })
            }
        })
        put("customButtons", buildJsonObject {
            for ((id, def) in data.customButtons) {
                put(id, buildJsonObject {
                    put("kind", JsonPrimitive(def.kind.jsonName))
                    put("display", JsonPrimitive(def.display))
                    def.imageFile?.let { put("imageFile", JsonPrimitive(it)) }
                    put("iconSizeDp", JsonPrimitive(def.iconSizeDp))
                    put("widthDp", JsonPrimitive(def.widthDp))
                    def.backgroundArgb?.let { put("backgroundArgb", JsonPrimitive(it)) }
                    def.fontSizeSp?.let { put("fontSizeSp", JsonPrimitive(it)) }
                    def.borderArgb?.let { put("borderArgb", JsonPrimitive(it)) }
                    if (def.borderWidthDp > 0f) put("borderWidthDp", JsonPrimitive(def.borderWidthDp))
                    def.pressedArgb?.let { put("pressedArgb", JsonPrimitive(it)) }
                    put("bindings", buildJsonObject {
                        for ((slot, binding) in def.bindings) {
                            put(slot.jsonName, buildJsonObject {
                                put("action", JsonPrimitive(binding.action.formatName))
                                binding.value?.let { put("value", JsonPrimitive(it)) }
                                binding.namedFunctionId?.let {
                                    put("namedFunctionId", JsonPrimitive(it))
                                }
                            })
                        }
                    })
                })
            }
        })
        put("customToolbars", buildJsonObject {
            for ((id, config) in data.customToolbars) {
                put(id, buildJsonObject {
                    put("name", JsonPrimitive(config.name))
                    put("buttons", JsonArray(config.buttons.map { entry ->
                        buildJsonObject {
                            put("ref", JsonPrimitive(entry.ref))
                            put("enabled", JsonPrimitive(entry.enabled))
                        }
                    }))
                    if (config.iconOverrides.isNotEmpty()) {
                        put("iconOverrides", buildJsonObject {
                            for ((ref, iconId) in config.iconOverrides) {
                                put(ref, JsonPrimitive(iconId))
                            }
                        })
                    }
                    put("background", when (val bg = config.background) {
                        is ToolbarBackground.Color -> buildJsonObject {
                            put("kind", JsonPrimitive("color"))
                            put("argb", JsonPrimitive(bg.argb))
                        }
                        is ToolbarBackground.Transparent -> buildJsonObject {
                            put("kind", JsonPrimitive("transparent"))
                        }
                        is ToolbarBackground.Image -> buildJsonObject {
                            put("kind", JsonPrimitive("image"))
                            put("file", JsonPrimitive(bg.file))
                        }
                    })
                })
            }
        })
        put("namedFunctions", buildJsonObject {
            for ((id, fn) in data.namedFunctions) {
                put(id, buildJsonObject {
                    put("name", JsonPrimitive(fn.name))
                    put("actions", JsonArray(fn.actions.map { binding ->
                        buildJsonObject {
                            put("action", JsonPrimitive(binding.action.formatName))
                            binding.value?.let { put("value", JsonPrimitive(it)) }
                        }
                    }))
                })
            }
        })
    }

    data class LoadResult(
        val data: ToolbarUserData,
        val corrupt: Boolean,
        val errorClass: String?,
    )

    /** 读文件：缺失＝空数据；损坏＝空数据＋corrupt 标志（调用方记日志，只记类名）。 */
    fun load(file: File): LoadResult {
        if (!file.exists()) return LoadResult(ToolbarUserData(), false, null)
        return try {
            val parsed = kotlinx.serialization.json.Json.parseToJsonElement(file.readText())
            val root = parsed as? JsonObject
                ?: return LoadResult(ToolbarUserData(), true, "NotObject")
            LoadResult(fromJson(root), false, null)
        } catch (e: Exception) {
            LoadResult(ToolbarUserData(), true, e.javaClass.simpleName)
        }
    }

    private fun fromJson(root: JsonObject): ToolbarUserData {
        val version = root["version"]?.let {
            (it as? JsonPrimitive)?.longOrNull
        } ?: 1L
        val customButtons = mutableMapOf<String, ToolbarCustomButton>()
        val customButtonsObj = root["customButtons"] as? JsonObject ?: JsonObject(emptyMap())
        for ((id, element) in customButtonsObj) {
            val obj = element as? JsonObject ?: continue
            val kind = CustomDisplayKind.entries.firstOrNull {
                it.jsonName == (obj["kind"] as? JsonPrimitive)?.contentOrNull
            } ?: continue
            val bindings = mutableMapOf<CustomButtonSlot, ToolbarActionBinding>()
            val bindingsObj = obj["bindings"] as? JsonObject ?: JsonObject(emptyMap())
            for ((slotName, bindingElement) in bindingsObj) {
                val slot = CustomButtonSlot.entries.firstOrNull { it.jsonName == slotName }
                    ?: continue
                val bindingObj = bindingElement as? JsonObject ?: continue
                val action = WhitelistAction.fromFormatName(
                    (bindingObj["action"] as? JsonPrimitive)?.contentOrNull ?: "",
                ) ?: continue
                val raw = ToolbarActionBinding(
                    action,
                    (bindingObj["value"] as? JsonPrimitive)?.contentOrNull,
                    (bindingObj["namedFunctionId"] as? JsonPrimitive)?.contentOrNull,
                )
                val (clean, _) = validateBinding(slot, raw)
                if (clean != null) bindings[slot] = clean
            }
            val def = ToolbarCustomButton(
                id = id,
                kind = kind,
                display = (obj["display"] as? JsonPrimitive)?.contentOrNull ?: "",
                imageFile = (obj["imageFile"] as? JsonPrimitive)?.contentOrNull,
                iconSizeDp = (obj["iconSizeDp"] as? JsonPrimitive)?.intOrNull
                    ?: DEFAULT_ICON_DP,
                widthDp = (obj["widthDp"] as? JsonPrimitive)?.intOrNull
                    ?: DEFAULT_WIDTH_DP,
                backgroundArgb = (obj["backgroundArgb"] as? JsonPrimitive)?.intOrNull,
                fontSizeSp = (obj["fontSizeSp"] as? JsonPrimitive)?.contentOrNull?.toFloatOrNull(),
                borderArgb = (obj["borderArgb"] as? JsonPrimitive)?.intOrNull,
                borderWidthDp = (obj["borderWidthDp"] as? JsonPrimitive)?.contentOrNull?.toFloatOrNull() ?: 0f,
                pressedArgb = (obj["pressedArgb"] as? JsonPrimitive)?.intOrNull,
                bindings = bindings,
            )
            if (validateCustomButton(def).isEmpty()) customButtons[id] = def
        }
        val namedFunctions = mutableMapOf<String, NamedFunction>()
        val namedObj = root["namedFunctions"] as? JsonObject ?: JsonObject(emptyMap())
        for ((id, element) in namedObj) {
            val obj = element as? JsonObject ?: continue
            val actions = mutableListOf<ToolbarActionBinding>()
            val actionsArray = obj["actions"] as? JsonArray ?: JsonArray(emptyList())
            for (item in actionsArray) {
                val bindingObj = item as? JsonObject ?: continue
                val action = WhitelistAction.fromFormatName(
                    (bindingObj["action"] as? JsonPrimitive)?.contentOrNull ?: "",
                ) ?: continue
                val raw = ToolbarActionBinding(
                    action,
                    (bindingObj["value"] as? JsonPrimitive)?.contentOrNull,
                    (bindingObj["namedFunctionId"] as? JsonPrimitive)?.contentOrNull,
                )
                // 命名功能内不允许再引用命名功能：内层引用逐项丢弃。
                val (clean, _) = validateBinding(null, raw, allowNamedRef = false)
                if (clean != null) actions += clean
            }
            val fn = NamedFunction(
                id = id,
                name = (obj["name"] as? JsonPrimitive)?.contentOrNull ?: "",
                actions = actions,
            )
            // 名空／动作空／重名（先到先得，后到的丢）皆整项丢弃。
            if (validateNamedFunction(fn, namedFunctions).isEmpty()) {
                namedFunctions[id] = fn
            }
        }
        val customToolbars = mutableMapOf<String, ToolbarCustomConfig>()
        val toolbarsObj = root["customToolbars"] as? JsonObject ?: JsonObject(emptyMap())
        for ((id, element) in toolbarsObj) {
            val obj = element as? JsonObject ?: continue
            val bgObj = obj["background"] as? JsonObject
            val background = when ((bgObj?.get("kind") as? JsonPrimitive)?.contentOrNull) {
                "color" -> (bgObj["argb"] as? JsonPrimitive)?.intOrNull?.let {
                    ToolbarBackground.Color(it)
                } ?: continue
                "transparent" -> ToolbarBackground.Transparent
                "image" -> (bgObj["file"] as? JsonPrimitive)?.contentOrNull?.let {
                    ToolbarBackground.Image(it)
                } ?: continue
                else -> continue
            }
            val buttons = parseEntries(obj["buttons"])
            val config = ToolbarCustomConfig(
                id = id,
                name = (obj["name"] as? JsonPrimitive)?.contentOrNull ?: "",
                buttons = buttons,
                background = background,
                iconOverrides = parseIconOverrides(
                    obj["iconOverrides"], buttons.map { it.ref }.toSet(),
                ),
            )
            if (validateCustomToolbar(config, customButtons).isEmpty()) {
                customToolbars[id] = config
            }
        }
        val skins = mutableMapOf<String, ToolbarSkinState>()
        val skinsObj = root["skins"] as? JsonObject ?: JsonObject(emptyMap())
        for ((skinId, element) in skinsObj) {
            val obj = element as? JsonObject ?: continue
            val buttons = parseEntries(obj["buttons"])
            val state = ToolbarSkinState(
                buttons = buttons,
                activeToolbarId = (obj["activeToolbarId"] as? JsonPrimitive)?.contentOrNull,
                iconOverrides = parseIconOverrides(
                    obj["iconOverrides"], buttons.map { it.ref }.toSet(),
                ),
            )
            // 悬空生效栏视为无配置（抉择期同样回落）；列内悬空引用在抉择期逐项跳过。
            skins[skinId] = state
        }
        val hideToolbar = (root["hideToolbar"] as? JsonPrimitive)?.booleanOrNull ?: false
        return ToolbarUserData(version, skins, customButtons, customToolbars, hideToolbar, namedFunctions)
    }

    private fun parseEntries(element: kotlinx.serialization.json.JsonElement?): List<ToolbarButtonEntry> {
        val array = element as? JsonArray ?: return emptyList()
        return array.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val ref = (obj["ref"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            val enabled = (obj["enabled"] as? JsonPrimitive)?.booleanOrNull ?: true
            ToolbarButtonEntry(ref, enabled)
        }
    }

    /**
     * 解析图标覆盖：缺字段＝空；悬空 ref（不在该列内）与非法值
     * 逐项丢弃（与按钮列悬空引用同口径），不拖垮整份配置。
     */
    private fun parseIconOverrides(
        element: kotlinx.serialization.json.JsonElement?,
        refs: Set<String>,
    ): Map<String, String> {
        val obj = element as? JsonObject ?: return emptyMap()
        val out = mutableMapOf<String, String>()
        for ((ref, valueElement) in obj) {
            if (ref !in refs) continue
            val value = (valueElement as? JsonPrimitive)?.contentOrNull ?: continue
            if (isValidIconOverride(value)) out[ref] = value
        }
        return out
    }

    /** 写文件：版本号＋1、临时文件＋原子改名；失败返回 false（调用方记日志）。 */
    fun save(file: File, data: ToolbarUserData): Boolean {
        return try {
            val next = data.copy(version = data.version + 1)
            val text = kotlinx.serialization.json.Json.encodeToString(
                kotlinx.serialization.json.JsonObject.serializer(), toJson(next),
            )
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(text)
            if (file.exists() && !file.delete()) return false
            tmp.renameTo(file)
        } catch (e: Exception) {
            false
        }
    }

    // ---- 500ms 防抖保存（与覆盖层存储同口径；测试与退出路径用 flush） ----

    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private var pending: ScheduledFuture<*>? = null
    private var pendingFile: File? = null
    private var pendingData: ToolbarUserData? = null

    @Synchronized
    fun saveDebounced(file: File, data: ToolbarUserData) {
        pending?.cancel(false)
        pendingFile = file
        pendingData = data
        pending = scheduler.schedule({
            val f: File?
            val d: ToolbarUserData?
            synchronized(this) {
                f = pendingFile
                d = pendingData
                pendingFile = null
                pendingData = null
            }
            if (f != null && d != null) save(f, d)
        }, 500, TimeUnit.MILLISECONDS)
    }

    @Synchronized
    fun flush() {
        pending?.cancel(false)
        val f = pendingFile
        val d = pendingData
        pendingFile = null
        pendingData = null
        if (f != null && d != null) save(f, d)
    }
}
