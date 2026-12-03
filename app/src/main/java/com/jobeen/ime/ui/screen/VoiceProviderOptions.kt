// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import com.jobeen.ime.base.speech.cloud.BuiltinPlugins
import com.jobeen.ime.base.speech.cloud.PluginMeta
import java.text.Collator
import java.util.Locale

/**
 * 语音服务商选项纯逻辑：服务商对话框行＋页内提示判定，不含 Android API，可单测。
 *
 * 选择模型与键盘路由同口径（见 KeyboardWindowView.tryStartCloudVoice）：
 * 首选插件 id 为空＝走本地离线模型；非空＝走该云端插件（仍受开启开关、
 * 密钥、预算、网络门控）。本文件只算“选了什么、状态如何”，不改路由；
 * 密钥只算“有／无”元数据，绝不读值。
 */
enum class VoiceProviderStatus {
    LOCAL_READY,
    LOCAL_NOT_DOWNLOADED,
    PLUGIN_READY,
    PLUGIN_SECRETS_MISSING,
}

data class VoiceProviderRow(
    val key: String,
    val isLocal: Boolean,
    val pluginId: String?,
    val selected: Boolean,
    val status: VoiceProviderStatus,
)

enum class VoiceProviderHint {
    NONE,
    NO_USABLE_ENGINE,
    PLUGIN_UNAVAILABLE,
    CLOUD_NOT_ENABLED,
    PLUGIN_SECRETS_MISSING,
}

/** 对话框行（数据层顺序）：本地行在首，其后为调用方传入顺序的已装插件；呈现层顺序见 [partitionProviderDialogRows]（在线组在前）。 */
fun voiceProviderRows(
    modelReady: Boolean,
    plugins: List<PluginMeta>,
    preferredId: String?,
    secretsMissingIds: Set<String>,
): List<VoiceProviderRow> {
    val rows = mutableListOf(
        VoiceProviderRow(
            key = "local",
            isLocal = true,
            pluginId = null,
            selected = preferredId == null,
            status = if (modelReady) VoiceProviderStatus.LOCAL_READY
            else VoiceProviderStatus.LOCAL_NOT_DOWNLOADED,
        ),
    )
    plugins.forEach { meta ->
        rows += VoiceProviderRow(
            key = meta.id,
            isLocal = false,
            pluginId = meta.id,
            selected = preferredId == meta.id,
            status = if (meta.id in secretsMissingIds) VoiceProviderStatus.PLUGIN_SECRETS_MISSING
            else VoiceProviderStatus.PLUGIN_READY,
        )
    }
    return rows
}

/**
 * 对话框分组：数据层本地在首，呈现层在线在前；
 * 在线组内内置插件在前、自定义插件在后，组内按展示名排序（中文按拼音序）。
 * displayName 只用于排序：对话框传已解析的展示名，其余调用方默认用 key。
 * 数据层顺序本身不变，只影响呈现；工具栏轮换不走本函数，顺序不受影响。
 */
fun partitionProviderDialogRows(
    rows: List<VoiceProviderRow>,
    displayName: (String) -> String = { it },
): Pair<List<VoiceProviderRow>, List<VoiceProviderRow>> {
    val collator = Collator.getInstance(Locale.CHINESE)
    val online = rows.filter { !it.isLocal }.sortedWith(
        compareBy<VoiceProviderRow> { !BuiltinPlugins.isBuiltin(it.key) }
            .thenBy(collator) { displayName(it.key) },
    )
    val local = rows.filter { it.isLocal }
    return online to local
}

/** 已装插件中缺密钥（任一声明凭证字段未存）的 id 集合。 */
fun pluginSecretsMissingIds(
    plugins: List<PluginMeta>,
    hasSecret: (pluginId: String, field: String) -> Boolean,
): Set<String> {
    return plugins.filter { meta ->
        meta.authHeaders.any { !hasSecret(meta.id, it.field) }
    }.map { it.id }.toSet()
}

/**
 * 引擎行标签：只写 Jime 元数据与实现能证明的能力，不搬对方标签集。
 * 本地＝流式 Zipformer 按住说话会话；内置云端插件＝WebSocket 流式实现；
 * 用户导入插件的传输方式由脚本自定、元数据未声明，故不标流式；
 * 方言／准确率等对方标签在 Jime 插件元数据中不存在，一律不写。
 */
enum class VoiceProviderTag {
    LOCAL,
    ONLINE,
    STREAMING,
    BUILTIN,
    CUSTOM,
}

/** 标签派生：本地行［本地，流式］；内置插件［在线，流式，内置］；用户插件［在线，自定义］。 */
fun voiceProviderTags(isLocal: Boolean, isBuiltin: Boolean): List<VoiceProviderTag> {
    return if (isLocal) {
        listOf(VoiceProviderTag.LOCAL, VoiceProviderTag.STREAMING)
    } else if (isBuiltin) {
        listOf(VoiceProviderTag.ONLINE, VoiceProviderTag.STREAMING, VoiceProviderTag.BUILTIN)
    } else {
        listOf(VoiceProviderTag.ONLINE, VoiceProviderTag.CUSTOM)
    }
}

/**
 * 首选语音输入法副标题的显示名来源（纯逻辑，可单测）：
 * 首选 id 为空＝本地离线模型（与对话框打勾、路由同口径：null＝本地）；
 * 已装插件有内置展示名则用展示名，否则用原始 id；首选指向已不在
 * 列表的插件时同样回落原始 id。
 */
sealed interface PreferredProviderDisplay {
    data object Local : PreferredProviderDisplay
    data class BuiltinName(val resId: Int) : PreferredProviderDisplay
    data class RawId(val id: String) : PreferredProviderDisplay
}

fun preferredProviderDisplay(
    preferredId: String?,
    preferredMeta: PluginMeta?,
): PreferredProviderDisplay = when {
    preferredId == null -> PreferredProviderDisplay.Local
    preferredMeta != null -> builtinDisplayName(preferredMeta.id)?.let {
        PreferredProviderDisplay.BuiltinName(it)
    } ?: PreferredProviderDisplay.RawId(preferredMeta.id)
    else -> PreferredProviderDisplay.RawId(preferredId)
}

/**
 * 页内提示判定（优先级即列出顺序）：
 * 无可用引擎（未选云端且本地未下载）＞已选插件不在已装列表（被删／过期首选）
 * ＞已选云端但开启开关关着＞已选插件缺密钥；其余为无提示。
 */
fun voiceProviderHint(
    preferredId: String?,
    modelReady: Boolean,
    optIn: Boolean,
    secretsMissingIds: Set<String>,
    preferredInstalled: Boolean,
): VoiceProviderHint = when {
    preferredId == null && !modelReady -> VoiceProviderHint.NO_USABLE_ENGINE
    preferredId != null && !preferredInstalled -> VoiceProviderHint.PLUGIN_UNAVAILABLE
    preferredId != null && !optIn -> VoiceProviderHint.CLOUD_NOT_ENABLED
    preferredId != null && preferredId in secretsMissingIds -> VoiceProviderHint.PLUGIN_SECRETS_MISSING
    else -> VoiceProviderHint.NONE
}

/**
 * 工具栏“语音插件”轮换：按 [voiceProviderRows] 顺序，在可用行里循环切到下一行。
 * 可用＝本地已下载（LOCAL_READY）或插件就绪且云端已开启（PLUGIN_READY + optIn）。
 * 未下载的本地、缺密钥的插件、云端未开启时的插件一律跳过：键盘上没有
 * 设置页那套隐私确认框，不静默改云端 consent（见 VoiceSettingsScreen 的
 * optInConfirmTarget），也跳过路由时仍会被门控挡下的行。
 * 返回要写入的首选 id（本地为 null）；当前即唯一可用行时不切；
 * 无任何可用行时不切。
 */
sealed interface VoiceRotateResult {
    /** 切到目标：本地为 null，插件为 id。 */
    data class Rotated(val targetPluginId: String?) : VoiceRotateResult

    /** 当前即唯一可用行，无变化。 */
    data object Unchanged : VoiceRotateResult

    /** 无任何可用行。 */
    data object NoUsable : VoiceRotateResult
}

fun nextVoiceProvider(
    rows: List<VoiceProviderRow>,
    currentPreferred: String?,
    optIn: Boolean,
): VoiceRotateResult {
    fun isUsable(row: VoiceProviderRow): Boolean = when {
        row.isLocal -> row.status == VoiceProviderStatus.LOCAL_READY
        else -> row.status == VoiceProviderStatus.PLUGIN_READY && optIn
    }
    if (rows.none(::isUsable)) return VoiceRotateResult.NoUsable
    val currentIndex = when (currentPreferred) {
        null -> rows.indexOfFirst { it.isLocal }
        else -> rows.indexOfFirst { it.key == currentPreferred }
    }
    for (step in 1..rows.size) {
        val index = (currentIndex + step).mod(rows.size)
        val row = rows[index]
        if (!isUsable(row)) continue
        if (index == currentIndex) return VoiceRotateResult.Unchanged
        return VoiceRotateResult.Rotated(if (row.isLocal) null else row.pluginId)
    }
    return VoiceRotateResult.NoUsable
}

/**
 * V-低1（WO36）：语音总开关落盘失败是否给 toast。
 * 入参即 [com.jobeen.ime.base.speech.VoiceInputSwitchStore.setEnabled] 的
 * 返回值（成功／同值 true，落盘失败 false）：只有失败才 toast，成功与
 * 同值（无需写盘）都不 toast。Toast 调用本身在 Compose 页
 * （VoiceSettingsScreen.onCheckedChange）里接线，JVM 测不了；本函数
 * 是该接线的可测前提——页内只按它决定弹不弹，UI 回弹仍靠重读 store
 * 真值（见该处注释），与 toast 判定无关。
 */
fun voiceSwitchSaveFailed(setEnabledResult: Boolean): Boolean = !setEnabledResult
