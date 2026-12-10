// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.ui.graphics.Color
import com.jobeen.ime.data.keyboard.theme.KeyboardColors
import com.jobeen.ime.input.keyboard.key.KeyDef
import org.junit.Assert.assertEquals
import org.junit.Test

/** 热力图按键盘皮肤上色（2026-12-10 施工单 18 第 4 项）的纯函数单测。 */
class InputStatsHeatSkinTest {

    private fun skinFixture(): KeyboardColors.ColorScheme {
        val panel = KeyboardColors.ColorScheme.PanelColors(
            background = 0xFF101010.toInt(),
            toolbarText = 0xFF101010.toInt(),
            toolbarActived = 0xFF101010.toInt(),
            toolbarIcon = 0xFF101010.toInt(),
            candidateBackground = 0xFF101010.toInt(),
            candidateText = 0xFF101010.toInt(),
            candidateIndex = 0xFF101010.toInt(),
            candidateDivider = 0xFF101010.toInt(),
            toolbarPressed = 0xFF101010.toInt(),
        )
        val pinner = KeyboardColors.ColorScheme.PinnerColors(
            background = 0xFF101010.toInt(),
            textColor = 0xFF101010.toInt(),
            secondaryTextColor = 0xFF101010.toInt(),
        )
        return KeyboardColors.ColorScheme(
            keyBackground = 0xFF111111.toInt(),
            keyPressed = 0xFF111111.toInt(),
            keyBorderStroke = 0xFF111111.toInt(),
            specialKeyBackground = 0xFF222222.toInt(),
            specialKeyPressed = 0xFF222222.toInt(),
            specialKeyBorderStroke = 0xFF222222.toInt(),
            accentKeyBackground = 0xFF333333.toInt(),
            accentKeyPressed = 0xFF333333.toInt(),
            accentKeyBorderStroke = 0xFF333333.toInt(),
            keyText = 0xFFAAAAAA.toInt(),
            specialKeyText = 0xFFBBBBBB.toInt(),
            accentKeyText = 0xFFCCCCCC.toInt(),
            altText = 0xFFDDDDDD.toInt(),
            background = 0xFF000000.toInt(),
            panel = panel,
            pinner = pinner,
        )
    }

    @Test
    fun heatKeyFaceColors_variantPicksSkinSlots() {
        val skin = skinFixture()
        val normal = KeyDef.Appearance.Variant.Normal
        val alt = KeyDef.Appearance.Variant.Alternative
        val accent = KeyDef.Appearance.Variant.Accent
        assertEquals(Color(0xFF111111.toInt()) to Color(0xFFAAAAAA.toInt()), heatKeyFaceColors(normal, skin))
        assertEquals(Color(0xFF222222.toInt()) to Color(0xFFBBBBBB.toInt()), heatKeyFaceColors(alt, skin))
        assertEquals(Color(0xFF333333.toInt()) to Color(0xFFCCCCCC.toInt()), heatKeyFaceColors(accent, skin))
        // 与键盘实取色链同口径：AltForeground 同 Normal，None 面透明、字 keyText。
        assertEquals(
            Color(0xFF111111.toInt()) to Color(0xFFAAAAAA.toInt()),
            heatKeyFaceColors(KeyDef.Appearance.Variant.AltForeground, skin),
        )
        assertEquals(
            Color.Transparent to Color(0xFFAAAAAA.toInt()),
            heatKeyFaceColors(KeyDef.Appearance.Variant.None, skin),
        )
    }

    @Test
    fun heatCellColor_untouchedIsBaseTouchedIsPrimaryOverBase() {
        val base = Color.Blue
        val primary = Color.Red
        // 未点击：原样键面色。
        assertEquals(base, heatCellColor(base, 0f, primary))
        assertEquals(base, heatCellColor(base, -0.5f, primary))
        // 最高键（fraction 1）：强调色 0.60 叠在键面上 → r 0.6、b 0.4。
        val hot = heatCellColor(base, 1f, primary)
        assertEquals(0.6f, hot.red, 0.001f)
        assertEquals(0f, hot.green, 0.001f)
        assertEquals(0.4f, hot.blue, 0.001f)
        assertEquals(1f, hot.alpha, 0.001f)
        // 最低频（fraction 0.25）：强调色 0.20+0.40*0.25＝0.30 叠在键面上 → r 0.3、b 0.7
        // （Color 浮点构造按 8 位量化：0.3→77/255，允差 0.005）。
        val quarter = heatCellColor(base, 0.25f, primary)
        assertEquals(0.3f, quarter.red, 0.005f)
        assertEquals(0.7f, quarter.blue, 0.005f)
    }
}
