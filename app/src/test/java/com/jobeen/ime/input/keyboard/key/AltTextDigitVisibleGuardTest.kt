package com.jobeen.ime.input.keyboard.key

import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

/** 九宫格数字副标签不得被注解留白 padding 吃掉内容宽（只剩小点）。 */
class AltTextDigitVisibleGuardTest {
    @Test
    fun altTextHasNoAnnotationPaddingLayer() {
        val src = File(
            "src/main/java/com/jobeen/ime/input/keyboard/key/KeyView.kt",
        ).readText()
        assertFalse(src.contains("applyAnnotationPadding(altText"))
        assertFalse(src.contains("applyAnnotationPadding(topText"))
        assertFalse(src.contains("private fun applyAnnotationPadding"))
    }
}
