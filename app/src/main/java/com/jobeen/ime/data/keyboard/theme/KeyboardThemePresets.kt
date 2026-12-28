package com.jobeen.ime.data.keyboard.theme

import android.graphics.Color

object KeyboardThemePresets {

    @Volatile
    var customThemes: List<KeyboardTheme> = emptyList()
        private set

    fun setCustomThemes(themes: List<KeyboardTheme>) {
        customThemes = themes
    }

    val Amoled = KeyboardTheme(
        id = "amoled",
        name = "暗夜",
        colors = KeyboardColors.ColorScheme(
            keyBackground = Color.rgb(58, 58, 60),
            keyPressed = Color.rgb(72, 72, 74),
            // 皮肤深色按键无描边（键面纯色＋间距分隔），描边清零。
            keyBorderStroke = Color.argb(0, 0, 0, 0),
            specialKeyBackground = Color.rgb(58, 58, 60),
            specialKeyPressed = Color.rgb(72, 72, 74),
            specialKeyBorderStroke = Color.argb(0, 0, 0, 0),
            accentKeyBackground = Color.rgb(10, 132, 255), // #0A84FF，与面板活动色同值，皮肤内不留金色（2026-12-09）
            accentKeyPressed = Color.rgb(72, 72, 74),
            // 2026-11-05：内置描边全部去掉，回车强调键描边亦清零。
            accentKeyBorderStroke = Color.argb(0, 0, 0, 0),
            keyText = Color.rgb(255, 255, 255),
            specialKeyText = Color.rgb(255, 255, 255),
            accentKeyText = Color.rgb(255, 255, 255),
            // 皮肤深色次要文字（九键数字角标）#FFFFFF66。
            altText = Color.argb(102, 255, 255, 255),
            // 皮肤深色键盘底 #00000003，近纯黑。
            background = Color.rgb(0, 0, 0),
            panel = KeyboardColors.ColorScheme.PanelColors(
                // 与键盘底同黑，否则候选条与键区之间出一道深灰接缝；
                // 皮肤工具栏/候选面板底同样是 #00000003。
                background = Color.rgb(0, 0, 0),
                toolbarText = Color.rgb(255, 255, 255),
                toolbarActived = Color.rgb(10, 132, 255), // #0A84FF，与长按弹窗高亮同值（BaseKeyboard 的 LONG_PRESS_HIGHLIGHT_BLUE）
                toolbarIcon = Color.rgb(255, 255, 255),
                // 工具栏按压是半透明涟漪（峰值 alpha 160，见
                // KawaiiPanelView.startPressAnimation）叠在面板底 22 灰上，
                // 取键面 pressed 的 72 灰混合后对比仅 1.33、肉眼不可辨；
                // 取 specialKeyText 纯白，混合后约 7.6:1
                toolbarPressed = Color.rgb(255, 255, 255),
                candidateBackground = Color.argb(220, 22, 22, 22),
                candidateText = Color.rgb(255, 255, 255),
                candidateIndex = Color.rgb(130, 130, 130),
                candidateDivider = Color.argb(120, 130, 130, 130),
                selectedCandidateText = Color.rgb(35, 200, 145),
            ),
            pinner = KeyboardColors.ColorScheme.PinnerColors(
                background = Color.rgb(22, 22, 22),
                textColor = Color.rgb(255, 255, 255),
                secondaryTextColor = Color.rgb(120, 120, 120),
            ),
            toastBackground = Color.rgb(36, 36, 38),
            toastText = Color.rgb(245, 245, 247),
        ),
    )

    val Light = KeyboardTheme(
        id = "light",
        name = "素白",
        colors = KeyboardColors.ColorScheme(
            keyBackground = Color.rgb(255, 255, 255),
            keyPressed = Color.rgb(230, 230, 230),
            // 2026-11-05：内置描边全部去掉（含回车强调键），三项描边透明。
            keyBorderStroke = Color.argb(0, 0, 0, 0),
            specialKeyText = Color.rgb(60, 60, 65),
            specialKeyBackground = Color.rgb(255, 255, 255),
            specialKeyPressed = Color.rgb(230, 230, 230),
            specialKeyBorderStroke = Color.argb(0, 0, 0, 0),
            accentKeyBackground = Color.rgb(10, 132, 255), // #0A84FF，与面板活动色同值，皮肤内不留金色（2026-12-09）
            accentKeyPressed = Color.rgb(8, 106, 204), // #0A84FF 按压加深，皮肤内不留金色（2026-12-09）
            accentKeyBorderStroke = Color.argb(0, 0, 0, 0),
            keyText = Color.rgb(0, 0, 0),
            accentKeyText = Color.rgb(255, 255, 255),
            altText = Color.rgb(120, 120, 125),
            background = Color.rgb(225, 226, 231),
            surfaceStyle = KeyboardColors.SurfaceStyle.Raised,
            panel = KeyboardColors.ColorScheme.PanelColors(
                background = Color.rgb(225, 226, 231),
                toolbarText = Color.rgb(20, 20, 20),
                toolbarActived = Color.rgb(10, 132, 255), // #0A84FF，与长按弹窗高亮同值（BaseKeyboard 的 LONG_PRESS_HIGHLIGHT_BLUE）
                toolbarIcon = Color.rgb(80, 80, 85),
                candidateBackground = Color.rgb(255, 255, 255),
                candidateText = Color.rgb(20, 20, 20),
                candidateIndex = Color.rgb(120, 120, 125),
                candidateDivider = Color.argb(100, 140, 140, 145),
                selectedCandidateText = Color.rgb(35, 200, 145),
                // 同暗夜：涟漪叠在面板底 225 灰上，230 与底几乎同色
                // （混合后约 1.0:1、不可见）；墨色取正文 keyText 纯黑、
                // 峰值 alpha 160，混合后约 5.8:1（alpha 120 时用深灰
                // 60,60,65 只有约 2.3:1，低于 3:1）
                toolbarPressed = Color.rgb(0, 0, 0),
            ),
            pinner = KeyboardColors.ColorScheme.PinnerColors(
                background = Color.rgb(255, 255, 255),
                textColor = Color.rgb(20, 20, 20),
                secondaryTextColor = Color.rgb(130, 130, 135),
            ),
            toastBackground = Color.rgb(45, 45, 48),
            toastText = Color.rgb(255, 255, 255),
        ),
    )

    val Sunset = KeyboardTheme(
        id = "sunset",
        name = "落日",
        colors = KeyboardColors.ColorScheme(
            keyBackground = Color.rgb(245, 238, 230),
            keyPressed = Color.rgb(230, 215, 200),
            // 2026-11-05：内置描边全部去掉（含回车强调键），三项描边透明。
            keyBorderStroke = Color.argb(0, 0, 0, 0),
            specialKeyBackground = Color.rgb(245, 238, 230),
            specialKeyPressed = Color.rgb(230, 215, 200),
            specialKeyBorderStroke = Color.argb(0, 0, 0, 0),
            accentKeyBackground = Color.rgb(242, 100, 25),
            accentKeyPressed = Color.rgb(220, 85, 15),
            accentKeyBorderStroke = Color.argb(0, 0, 0, 0),
            keyText = Color.rgb(50, 40, 35),
            specialKeyText = Color.rgb(120, 100, 90),
            accentKeyText = Color.rgb(255, 255, 255),
            altText = Color.rgb(140, 120, 110),
            background = Color.rgb(250, 245, 240),
            surfaceStyle = KeyboardColors.SurfaceStyle.Raised,
            panel = KeyboardColors.ColorScheme.PanelColors(
                background = Color.rgb(242, 235, 228),
                toolbarText = Color.rgb(50, 40, 35),
                toolbarActived = Color.rgb(10, 132, 255), // #0A84FF，与长按弹窗高亮同值（BaseKeyboard 的 LONG_PRESS_HIGHLIGHT_BLUE）
                toolbarIcon = Color.rgb(120, 100, 90),
                candidateBackground = Color.rgb(255, 255, 255),
                candidateText = Color.rgb(50, 40, 35),
                candidateIndex = Color.rgb(140, 120, 110),
                candidateDivider = Color.argb(100, 220, 200, 185),
                selectedCandidateText = Color.rgb(35, 200, 145),
                // 同上：原值与面板底 242,235,228 几乎同色（混合后约
                // 1.1:1）；墨色取正文 keyText 50,40,35、峰值 alpha 160，
                // 混合后约 4.1:1（暖灰 120,100,90 在 alpha 120 时只有
                // 约 1.9:1，低于 3:1）
                toolbarPressed = Color.rgb(50, 40, 35),
            ),
            pinner = KeyboardColors.ColorScheme.PinnerColors(
                background = Color.rgb(245, 238, 230),
                textColor = Color.rgb(50, 40, 35),
                secondaryTextColor = Color.rgb(120, 100, 90),
            ),
            toastBackground = Color.rgb(60, 50, 45),
            toastText = Color.rgb(255, 255, 255),
        ),
    )

    /**
     * Claude（作者 BIN，2026-12-27 Jobeen 令）：一套皮肤内含深浅
     * 两套配色（BinDark/BinLight 双槽，颜色模式切换，同默认卡
     * 双槽机制），不是两个皮肤。深色：深棕底＋陶橙强调，
     * 数值逐项取自他给的皮肤包深色版 pinyin_iphone_portrait.yaml
     * （下称源包，行号为该文件行），视频逐帧核对为同一深色态
     * （0 秒工具栏/键区、约 4 秒候选首选橙字、回车棕底橙字）。
     * 内置结构只有一个 accent 槽、回车无发送态分面：accent 取
     * 源包日常回车软底（换行/确定，视频态），源包发送态杏色
     * 实底 #F39B6D（源包:50）无槽可放，未带入。
     * 描边色按源包带入，与其余内置预设描边清零口径不同——
     * 源包键面靠描边分层。尺寸按源包带入（2026-12-28
     * Jobeen 令改源包尺寸，取代只换色）：圆角 9.5（源包:22）、
     * 描边宽 0.5（源包:23）、键内缩左右 3/上下 4（源包:15-19，
     * 功能键 :30-34、回车 :1727-1731 同值）；resolve 对
     * Claude 不再用用户圆角/间隙设置覆盖（见 KeyboardColors）。
     * 源包 keyboardHeight 216（:1）/底行宽度占比（回车
     * 20/100 :298 等）无预设字段，未带入。
     */
    val BinDark = KeyboardTheme(
        id = "bin-dark",
        name = "Claude",
        colors = KeyboardColors.ColorScheme(
            // 源包:20-24 keyBackgroundStyle 面/按压/描边。
            keyBackground = Color.rgb(57, 52, 49), // #393431
            keyPressed = Color.rgb(101, 67, 53), // #654335
            keyBorderStroke = Color.rgb(72, 65, 60), // #48413C
            // 源包:35-39 sysBackgroundStyle 面/按压/描边。
            specialKeyBackground = Color.rgb(44, 40, 38), // #2C2826
            specialKeyPressed = Color.rgb(81, 53, 41), // #513529
            specialKeyBorderStroke = Color.rgb(58, 52, 48), // #3A3430
            // 源包:1732-1736 returnSoftBg 面/按压/描边（日常回车）。
            accentKeyBackground = Color.rgb(81, 49, 38), // #513126
            accentKeyPressed = Color.rgb(103, 60, 42), // #673C2A
            accentKeyBorderStroke = Color.rgb(112, 69, 50), // #704532
            // 源包:355 qButtonFg 主字；:254 候选展开/功能字同值。
            keyText = Color.rgb(248, 242, 234), // #F8F2EA
            specialKeyText = Color.rgb(248, 242, 234), // #F8F2EA
            // 源包:318 enterFg 回车字（空格/中英激活字同值，:1628）。
            accentKeyText = Color.rgb(255, 167, 122), // #FFA77A
            // 源包:373 qButtonUpFg 上滑角标字。
            altText = Color.rgb(229, 171, 133), // #E5AB85
            // 源包:12 keyboardBackgroundStyle 键盘底。
            background = Color.rgb(30, 27, 25), // #1E1B19
            // 源包尺寸（出处见类注释）：圆角/描边宽/键内缩。
            cornerRadius = 9.5f,
            keyBorderWidthDp = 0.5f,
            keyHMargin = 3f,
            keyVMargin = 4f,
            panel = KeyboardColors.ColorScheme.PanelColors(
                // 源包:73 toolbarStyle 底＝键盘底；:190 候选条底同。
                background = Color.rgb(30, 27, 25), // #1E1B19
                // 源包:118 工具栏图标常态字/图标色。
                toolbarText = Color.rgb(255, 255, 255), // #FFFFFF
                // 源包:119 工具栏图标高亮色（陶橙强调）。
                toolbarActived = Color.rgb(217, 119, 87), // #D97757
                toolbarIcon = Color.rgb(255, 255, 255), // #FFFFFF
                // 源包无候选药丸底（候选平铺于条底，视频约 4 秒）：
                // 药丸底与面板底同值即平铺。
                candidateBackground = Color.rgb(30, 27, 25), // #1E1B19
                // 源包:202-204 candidateStyle 字/序号/注释。
                candidateText = Color.rgb(248, 242, 234), // #F8F2EA
                candidateIndex = Color.rgb(206, 191, 178), // #CEBFB2
                // 源包无分隔线色：取键描边 #48413C、alpha 沿暗夜
                // 分隔线 120（派生值，无源包出处）。
                candidateDivider = Color.argb(120, 72, 65, 60),
                // 源包:119 工具栏按压高亮同 toolbarActived。
                toolbarPressed = Color.rgb(217, 119, 87), // #D97757
                // 源包:205 preferredTextColor 首选候选橙字；
                // 选中候选同取此值。
                selectedCandidateText = Color.rgb(255, 167, 122), // #FFA77A
                candidateComment = Color.rgb(206, 191, 178), // #CEBFB2，源包:204
                // 源包:205-207 首选字/序号/注释；首选底无源包
                // 对应（平铺），preferredBackground 留空。
                preferredText = Color.rgb(255, 167, 122), // #FFA77A
                preferredComment = Color.rgb(255, 167, 122), // #FFA77A
                preferredIndex = Color.rgb(255, 167, 122), // #FFA77A
            ),
            pinner = KeyboardColors.ColorScheme.PinnerColors(
                // 源包:67 preedit 底＝键盘底；:71 preedit 字色。
                background = Color.rgb(30, 27, 25), // #1E1B19
                textColor = Color.rgb(206, 191, 178), // #CEBFB2
                secondaryTextColor = Color.rgb(206, 191, 178), // #CEBFB2
            ),
            // toast 无源包对应：不写，走默认
            // （specialKeyBackground 底＋keyText 字）。
        ),
    )

    /**
     * Claude 浅色色板：数值逐项取自皮肤包浅色版
     * light/pinyin_iphone_portrait.yaml（下称源包浅，行号为该
     * 文件行，与深色版同构同行号）。暖纸底＋陶土强调；发送态
     * 实底 #B34C2A（源包浅:50）同样无槽可放，未带入。
     */
    val BinLight = KeyboardTheme(
        id = "bin-light",
        name = "Claude",
        colors = KeyboardColors.ColorScheme(
            // 源包浅:20-24 keyBackgroundStyle 面/按压/描边。
            keyBackground = Color.rgb(255, 253, 250), // #FFFDFA
            keyPressed = Color.rgb(247, 216, 197), // #F7D8C5
            keyBorderStroke = Color.rgb(233, 222, 210), // #E9DED2
            // 源包浅:35-39 sysBackgroundStyle 面/按压/描边。
            specialKeyBackground = Color.rgb(228, 216, 202), // #E4D8CA
            specialKeyPressed = Color.rgb(235, 196, 170), // #EBC4AA
            specialKeyBorderStroke = Color.rgb(220, 205, 189), // #DCCDBD
            // 源包浅:1732-1736 returnSoftBg 面/按压/描边（日常回车）。
            accentKeyBackground = Color.rgb(247, 214, 192), // #F7D6C0
            accentKeyPressed = Color.rgb(240, 181, 147), // #F0B593
            accentKeyBorderStroke = Color.rgb(239, 191, 162), // #EFBFA2
            // 源包浅:355 qButtonFg 主字；:1526 shiftFg 功能字同值。
            keyText = Color.rgb(44, 36, 31), // #2C241F
            specialKeyText = Color.rgb(44, 36, 31), // #2C241F
            // 源包浅:318 enterFg 回车字（空格字同值，:1628）。
            accentKeyText = Color.rgb(161, 67, 36), // #A14324
            // 源包浅:373 qButtonUpFg 上滑角标字。
            altText = Color.rgb(137, 82, 56), // #895238
            // 源包浅:12 keyboardBackgroundStyle 键盘底。
            background = Color.rgb(241, 234, 225), // #F1EAE1
            surfaceStyle = KeyboardColors.SurfaceStyle.Raised,
            // 源包浅尺寸同深色（同构同行号）：圆角 9.5
            // （源包浅:22）、描边宽 0.5（:23）、键内缩左右 3/
            // 上下 4（:15-19）。
            cornerRadius = 9.5f,
            keyBorderWidthDp = 0.5f,
            keyHMargin = 3f,
            keyVMargin = 4f,
            panel = KeyboardColors.ColorScheme.PanelColors(
                // 源包浅:73 toolbarStyle 底＝键盘底；候选条底同。
                background = Color.rgb(241, 234, 225), // #F1EAE1
                // 源包浅:118 工具栏图标常态色。
                toolbarText = Color.rgb(0, 0, 0), // #000000
                // 源包浅:119 工具栏图标高亮色（陶橙强调）。
                toolbarActived = Color.rgb(217, 119, 87), // #D97757
                toolbarIcon = Color.rgb(0, 0, 0), // #000000
                // 候选平铺于条底（同深色版口径）：药丸底＝面板底。
                candidateBackground = Color.rgb(241, 234, 225), // #F1EAE1
                // 源包浅:202-204 candidateStyle 字/序号/注释。
                candidateText = Color.rgb(44, 36, 31), // #2C241F
                candidateIndex = Color.rgb(103, 87, 78), // #67574E
                // 源包无分隔线色：取键描边 #E9DED2、alpha 沿暗夜
                // 分隔线 120（派生值，无源包出处）。
                candidateDivider = Color.argb(120, 233, 222, 210),
                // 源包浅:119 工具栏按压高亮同 toolbarActived。
                toolbarPressed = Color.rgb(217, 119, 87), // #D97757
                // 源包浅:205 preferredTextColor 首选候选陶土字；
                // 选中候选同取此值。
                selectedCandidateText = Color.rgb(161, 67, 36), // #A14324
                candidateComment = Color.rgb(103, 87, 78), // #67574E，源包浅:204
                // 源包浅:205-207 首选字/序号/注释；首选底平铺留空。
                preferredText = Color.rgb(161, 67, 36), // #A14324
                preferredComment = Color.rgb(161, 67, 36), // #A14324
                preferredIndex = Color.rgb(161, 67, 36), // #A14324
            ),
            pinner = KeyboardColors.ColorScheme.PinnerColors(
                // 源包浅:67 preedit 底＝键盘底；:71 preedit 字色。
                background = Color.rgb(241, 234, 225), // #F1EAE1
                textColor = Color.rgb(103, 87, 78), // #67574E
                secondaryTextColor = Color.rgb(103, 87, 78), // #67574E
            ),
            // toast 无源包对应：不写，走默认。
        ),
    )

    val Monet = KeyboardTheme(
        id = MonetPalette.ID,
        name = "莫奈色",
        colors = MonetPalette.LightFallback,
    )

    val ALL: List<KeyboardTheme>
        get() = listOf(
            Amoled,
            Light,
            Sunset,
            BinDark,
            BinLight,
            Monet,
        ) + customThemes
}