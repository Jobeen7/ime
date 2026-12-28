package com.jobeen.ime.data.keyboard.theme

import android.content.Context
import com.jobeen.ime.data.manager.KeyboardManager
import com.jobeen.ime.skin.library.SkinColorMode as LibraryColorMode
import com.jobeen.ime.skin.library.SkinLibraryPrefs
import com.jobeen.ime.skin.runtime.SkinColorMode
import kotlinx.serialization.Serializable

object KeyboardColors {

    @Serializable
    enum class SurfaceStyle {
        Raised,
        Flat,
    }

    @Serializable
    data class ColorScheme(
        val keyBackground: Int,
        val keyPressed: Int,
        val keyBorderStroke: Int,
        val specialKeyBackground: Int,
        val specialKeyPressed: Int,
        val specialKeyBorderStroke: Int,
        val accentKeyBackground: Int,
        val accentKeyPressed: Int,
        val accentKeyBorderStroke: Int,
        val keyText: Int,
        val specialKeyText: Int,
        val accentKeyText: Int,
        val altText: Int,
        val background: Int,
        val surfaceStyle: SurfaceStyle = SurfaceStyle.Raised,
        val cornerRadius: Float = 5f,
        /** 按键边框宽（dp；皮肤无此字段时为 1）。 */
        val keyBorderWidthDp: Float = 1f,
        val keyHMargin: Float = 3f,
        val keyVMargin: Float = 4f,
        val panel: PanelColors,
        val pinner: PinnerColors,
        val toastBackground: Int = specialKeyBackground,
        val toastText: Int = keyText,
    ) {
        @Serializable
        data class PanelColors(
            val background: Int,
            val toolbarText: Int,
            val toolbarActived: Int,
            val toolbarIcon: Int,
            val candidateBackground: Int,
            val candidateText: Int,
            val candidateIndex: Int,
            val candidateDivider: Int,
            val toolbarPressed: Int,
            /** 选中候选文字色：未指定时与 candidateText 同值（旧行为不变）。 */
            val selectedCandidateText: Int = candidateText,
            /**
             * 候选注释色（审计 I 项）：null = 未指定（渲染回落
             * candidateIndex；旧画笔此前从未赋值、恒为黑色，
             * 此处接线后注释色首次跟随主题，见 Paints）。
             */
            val candidateComment: Int? = null,
            /**
             * 候选按压底色（审计 I 项）：null = 未指定（渲染回落
             * candidateBackground；此前按压无任何视觉反馈）。
             */
            val candidatePressed: Int? = null,
            /**
             * 首选候选色（审计 I 项）：第 1 个候选的底／文字／
             * 注释／序号色；null = 未指定（首选着色关闭）。
             * 不设对端默认值：三参考皮肤的首选绿各不相同
             * （#23C891 / #27dfa1 / #1fb382），无统一值可取。
             */
            val preferredBackground: Int? = null,
            val preferredText: Int? = null,
            val preferredComment: Int? = null,
            val preferredIndex: Int? = null,
            /**
             * 竖网格分隔线色（审计 I 项）：null = 未指定（回落
             * candidateDivider）。横条分隔线不走此字段。
             */
            val verticalSeparator: Int? = null,
        )

        @Serializable
        data class PinnerColors(
            val background: Int,
            val textColor: Int,
            val secondaryTextColor: Int,
        ) {
            companion object {
                fun from(c: ColorScheme) = PinnerColors(
                    background = c.keyBackground,
                    textColor = c.accentKeyText,
                    secondaryTextColor = c.altText,
                )
            }
        }
    }

    fun resolve(context: Context): ColorScheme {
        val theme = themeFor(context)
        // 莫奈色是动态主题：Android 12+ 跟随系统 Material You 取色，
        // 低版本或取色失败时 MonetPalette 内部回落静态色板。
        val c = if (theme.id == MonetPalette.ID) {
            MonetPalette.build(context, SkinColorMode.isDark(context))
        } else theme.colors
        val userRadius = KeyboardManager.Keyboard.KeyRadius.getDp(context).toFloat()
        val userHMargin = KeyboardManager.Keyboard.Gap.getHorizontalDp(context).toFloat()
        val userVMargin = KeyboardManager.Keyboard.Gap.getVerticalDp(context).toFloat()
        return applyUserGeometry(c, theme.id, userRadius, userHMargin, userVMargin)
    }

    /**
     * 用户圆角/间隙设置覆盖（纯函数，可 JVM 单测）：一般主题
     * 用用户设置；Claude（bin-light/bin-dark）尺寸按源包
     * （2026-12-28 Jobeen 令），预设值原样保留、不被覆盖，
     * 否则写进预设的源包尺寸永远不生效。
     */
    fun applyUserGeometry(
        c: ColorScheme,
        themeId: String,
        userRadius: Float,
        userHMargin: Float,
        userVMargin: Float,
    ): ColorScheme =
        if (themeId == KeyboardTheme.BIN_LIGHT_ID ||
            themeId == KeyboardTheme.BIN_DARK_ID
        ) {
            c
        } else {
            c.copy(
                cornerRadius = userRadius,
                keyHMargin = userHMargin,
                keyVMargin = userVMargin,
            )
        }

    /**
     * 内置主题深浅的唯一决定因素（2026-11-03：只留颜色模式三项）。
     * 卡片只选主题家族（默认双槽／莫奈色／导入固定主题），深浅一律由
     * 颜色模式决定，默认与自定义皮肤同口径（自定义皮肤见快照分支的
     * SkinColorMode.isDark，与此同源）：
     * - LIGHT/DARK：强制取对应浅色／深色槽位（莫奈色与导入固定主题
     *   经 applyFixedTheme 写进当前槽位后在此生效）；
     * - SYSTEM：主题 id 在浅／深槽位对内时按系统深浅取槽位（选了
     *   跟随就强制跟随，旧的顶栏关跟随固定住默认对的遗留状态不再
     *   生效）；主题 id 在槽位对之外时返回固定主题本身（莫奈色调
     *   色板自身按系统深浅分支；单色板导入主题无深浅变体，保持原样）。
     * 纯函数，可 JVM 单测。
     */
    fun effectiveBuiltinThemeId(
        mode: LibraryColorMode,
        themeId: String,
        lightThemeId: String,
        darkThemeId: String,
        isSystemDark: Boolean,
    ): String = when (mode) {
        LibraryColorMode.LIGHT -> lightThemeId
        LibraryColorMode.DARK -> darkThemeId
        LibraryColorMode.SYSTEM -> when (themeId) {
            lightThemeId, darkThemeId ->
                if (isSystemDark) darkThemeId else lightThemeId
            else -> themeId
        }
    }

    /** 固定主题写槽决策（纯函数）：浅色／深色写当前槽，跟随系统不写槽。 */
    fun fixedThemeSlot(mode: LibraryColorMode): LibraryColorMode? =
        mode.takeIf { it != LibraryColorMode.SYSTEM }

    /** 应用固定主题（莫奈色／导入）：通用 id 与当前模式槽位同写，
     * 否则浅色／深色下恒取旧槽位、点了不生效。 */
    fun applyFixedTheme(context: Context, themeId: String) {
        KeyboardManager.Keyboard.setThemeId(context, themeId)
        when (fixedThemeSlot(SkinLibraryPrefs.getColorMode(context))) {
            LibraryColorMode.LIGHT ->
                KeyboardManager.Keyboard.setLightThemeId(context, themeId)
            LibraryColorMode.DARK ->
                KeyboardManager.Keyboard.setDarkThemeId(context, themeId)
            else -> Unit
        }
    }

    /**
     * 这份配色是否就是 Claude 皮肤实际生效的色板（纯函数）：
     * Claude 不被用户圆角/间隙覆盖（见 applyUserGeometry），
     * 生效时 resolve 原样返回预设色板，故可按值比对。副标位置
     * 等「只对 Claude」的排版判定看实际传入键盘的 colors，
     * 不看偏好里的主题 id——缓存配色未刷新/预览用别家色板时，
     * 偏好 id 与实际渲染的皮肤并不一致。
     */
    fun isClaudeScheme(colors: ColorScheme): Boolean =
        colors == KeyboardThemePresets.BinLight.colors ||
            colors == KeyboardThemePresets.BinDark.colors

    fun themeFor(context: Context): KeyboardTheme {
        // 颜色模式唯一决定逻辑（见 effectiveBuiltinThemeId）。
        // 深浅判定传 SkinColorMode.isDark（UiModeManager 显式值
        // 优先）：SYSTEM 模式下它等于已解决的系统夜间态（与
        // effectiveBuiltinThemeId 的 SYSTEM 分支所需完全一致），
        // LIGHT/DARK 模式下该参数本就不用，不存在模式
        // double-apply。
        val isDark = SkinColorMode.isDark(context)
        val themeId = effectiveBuiltinThemeId(
            SkinLibraryPrefs.getColorMode(context),
            KeyboardManager.Keyboard.getThemeId(context),
            KeyboardManager.Keyboard.getLightThemeId(context),
            KeyboardManager.Keyboard.getDarkThemeId(context),
            isDark,
        )
        return KeyboardTheme.byId(themeId)
    }
}
