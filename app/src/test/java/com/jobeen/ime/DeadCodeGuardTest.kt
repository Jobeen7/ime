// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 死代码守卫（2026-12-16 核查 D5）：未用 import 此前无任何
 * 检查拦截，靠人工扫才发现 5 处。本测试扫 main＋test 全部
 * Kotlin 文件：import 的简单名在文件其余部分零出现即未用。
 *
 * 豁免：操作符／委托 import（getValue、setValue、plus 等）
 * 使用处不写名字，天然零出现，按名豁免；通配 import 不查。
 * 注释里的名字算出现（保守：宁可漏报注释引用，不误报
 * KDoc 链接用的 import）。
 */
class DeadCodeGuardTest {

    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(6) {
            val current = dir ?: return@repeat
            if (File(current, "app/src/main").isDirectory) return current
            dir = current.parentFile
        }
        error("找不到仓库根（user.dir=${System.getProperty("user.dir")}）")
    }

    @Test
    fun noUnusedImports() {
        val operatorImports = setOf(
            "getValue", "setValue", "plus", "minus", "times", "div", "rem",
            "invoke", "iterator", "contains", "get", "set", "unaryMinus",
            "unaryPlus", "not", "inc", "dec", "rangeTo", "rangeUntil",
            "component1", "component2", "component3", "component4", "component5",
        )
        val importRegex = Regex("^import ([\\w.]+)(?: as (\\w+))?$")
        val unused = mutableListOf<String>()
        for (sourceRoot in listOf("app/src/main", "app/src/test")) {
            File(repoRoot(), sourceRoot).walkTopDown()
                .filter { it.isFile && it.name.endsWith(".kt") }
                .forEach { file ->
                    val text = file.readText()
                    for ((index, line) in text.lines().withIndex()) {
                        val match = importRegex.matchEntire(line.trim()) ?: continue
                        val name = match.groupValues[2]
                            .ifEmpty { match.groupValues[1].substringAfterLast('.') }
                        if (name == "*" || name in operatorImports) continue
                        val uses = Regex("\\b${Regex.escape(name)}\\b")
                            .findAll(text).count()
                        if (uses <= 1) {
                            unused += "${file.path}:${index + 1}: ${line.trim()}"
                        }
                    }
                }
        }
        assertTrue(
            "未用 import（删掉或说明用途）：\n" + unused.joinToString("\n"),
            unused.isEmpty(),
        )
    }
}
