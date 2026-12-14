package com.jobeen.ime.skin.model

/**
 * 皮肤几何与类型注册（自 SkinModel.kt 迁出的活声明；
 * 配色／键盘类型等活代码在用）。
 */

/**
 * 内置键盘类型名（skin.json `keyboards` 表的保留键；其余任意非空
 * 键均为自定义类型，与方案正交——类型切换不改方案，方案切换
 * 不改类型）。手机竖/横屏两方向共用此表，不分设备形态。
 */
object KeyboardTypes {
    const val ALPHABETIC = "alphabetic"
    const val PINYIN = "pinyin"
    const val EMOJIS = "emojis"
    const val IMAGES = "images"
    const val NUMERIC = "numeric"
    const val NUMBER_PAD = "numberPad"
    const val SYMBOLIC = "symbolic"

    /** 7 个内置类型。 */
    val BUILTIN: Set<String> = setOf(
        ALPHABETIC, PINYIN, EMOJIS, IMAGES, NUMERIC, NUMBER_PAD, SYMBOLIC,
    )

    /** 主键盘类型：中英切换只在这两者之间往返。 */
    val MAIN: Set<String> = setOf(PINYIN, ALPHABETIC)

    /**
     * 临时类型：只活在当前一次附着内，永不写持久化，收起或
     * 切走即复位（不跨收起、不进 last 往返链）。目前仅此一名；
     * 其它 temp_ 前缀名不具此语义（按普通自定义类型处理）。
     */
    const val TEMP_PINYIN = "temp_pinyin"

    /** 工具类型（keyboards 表条目，非键盘类）：布局切换板 / 返回路径板 / 悬浮面板。 */
    const val LAYOUT_SWITCH = "layoutSwitch"
    const val RETURN_PATH = "returnPath"
    const val FLOAT_PANEL = "floatPanel"

    /** 工具类型集（表条目口径；绑定布局时走通用布局键盘，无绑定时走内置工具板）。 */
    val TOOL: Set<String> = setOf(LAYOUT_SWITCH, RETURN_PATH, FLOAT_PANEL)

    fun isTemp(type: String?): Boolean = type == TEMP_PINYIN
}
