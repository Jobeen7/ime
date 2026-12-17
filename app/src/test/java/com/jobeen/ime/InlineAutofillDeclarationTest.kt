// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 内联自动填充声明（2026-12-17）：两个回调
 * （onCreateInlineSuggestionsRequest／onInlineSuggestionsResponse）
 * 早已实现，但 input-method 元数据没声明
 * supportsInlineSuggestions，系统不发内联建议，回调永不触发。
 * 属性是 Android 11（API 30）才有的，minSdk 24，故声明放
 * res/xml-v30，基础 xml 保持原样供旧系统用。
 */
class InlineAutofillDeclarationTest {

    private fun source(relative: String): String {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(6) {
            val current = dir ?: return@repeat
            val candidate = File(current, relative)
            if (candidate.isFile) return candidate.readText()
            dir = current.parentFile
        }
        error("找不到源码：$relative")
    }

    @Test
    fun `xml-v30 声明支持内联建议且与基础版同构`() {
        val v30 = source("app/src/main/res/xml-v30/ime_input_method.xml")
        assertTrue(
            "xml-v30 须声明 supportsInlineSuggestions=true",
            v30.contains("android:supportsInlineSuggestions=\"true\""),
        )
        // 与基础版同构：设置入口与子类型不变，只多这一行声明。
        assertTrue(v30.contains("android:settingsActivity=\"com.jobeen.ime.ui.MainActivity\""))
        assertTrue(v30.contains("android:imeSubtypeMode=\"keyboard\""))
        val base = source("app/src/main/res/xml/ime_input_method.xml")
        assertTrue(
            "基础 xml 不得带 API 30 属性（minSdk 24）",
            !base.contains("supportsInlineSuggestions"),
        )
    }
}
