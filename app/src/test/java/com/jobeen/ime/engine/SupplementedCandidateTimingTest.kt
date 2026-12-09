// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.engine

import com.jobeen.ime.engine.data.EngineMessage
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P1-2 附带：生僻字补字主机侧计时（只测、不发版、不加常驻探针）。
 *
 * 决策依据：.14 的 CANDIDATE_RESTORE 均值 6.6ms 已框住整条还原路径；
 * 本单测在主机侧量补字本体（supplementedCandidateFrame，纯函数）
 * 在真实规模（每页 10 候选）与压力规模（100 候选）下的均值。
 * 均值远低于 1ms 即占比可忽略、不动补字；反之另立项。
 *
 * 计时口径：预热 50 次（JIT）后测 200 次取均值；断言 bound 取 1ms，
 * 是 6.6ms 预算的约 1/6、实测值的两个数量级以上，防主机抖动误判。
 */
class SupplementedCandidateTimingTest {

    private fun candidates(n: Int, withRareAtEnd: Boolean = false): List<EngineMessage.Candidate> {
        val list = (0 until n).map { i ->
            EngineMessage.Candidate(index = i, text = "词$i")
        }
        if (!withRareAtEnd) return list
        return list.dropLast(1) + EngineMessage.Candidate(index = n - 1, text = "佢")
    }

    private fun meanNanos(block: () -> Unit): Double {
        repeat(50) { block() }
        val iterations = 200
        val start = System.nanoTime()
        repeat(iterations) { block() }
        return (System.nanoTime() - start).toDouble() / iterations
    }

    @Test
    fun supplement_insertPath_typicalPage_isNegligible() {
        // 目标字不在表中：拷贝＋插到第 10 位（TARGET_INDEX=9）。
        val list = candidates(10)
        val meanNs = meanNanos {
            supplementedCandidateFrame(
                list, 0, -1, listOf("qu"), "", 0, false,
            ) { false }
        }
        println("supplement insert(10): mean=${meanNs / 1_000} us")
        assertTrue("insert(10) mean ${meanNs / 1_000}us should be < 1000us", meanNs < 1_000_000.0)
    }

    @Test
    fun supplement_insertPath_stressPage_isNegligible() {
        val list = candidates(100)
        val meanNs = meanNanos {
            supplementedCandidateFrame(
                list, 0, -1, listOf("qu"), "", 0, false,
            ) { false }
        }
        println("supplement insert(100): mean=${meanNs / 1_000} us")
        assertTrue("insert(100) mean ${meanNs / 1_000}us should be < 1000us", meanNs < 1_000_000.0)
    }

    @Test
    fun supplement_movePath_typicalPage_isNegligible() {
        // 目标字已在表尾：移位到第 10 位。
        val list = candidates(10, withRareAtEnd = true)
        val meanNs = meanNanos {
            supplementedCandidateFrame(
                list, 0, -1, listOf("qu"), "", 0, false,
            ) { false }
        }
        println("supplement move(10): mean=${meanNs / 1_000} us")
        assertTrue("move(10) mean ${meanNs / 1_000}us should be < 1000us", meanNs < 1_000_000.0)
    }

    @Test
    fun supplement_noTarget_isNegligible() {
        // 无补字目标：直接返回 null 的最快路径。
        val list = candidates(10)
        val meanNs = meanNanos {
            supplementedCandidateFrame(
                list, 0, -1, listOf("zzz"), "", 0, false,
            ) { false }
        }
        println("supplement no-target(10): mean=${meanNs / 1_000} us")
        assertTrue("no-target(10) mean ${meanNs / 1_000}us should be < 1000us", meanNs < 1_000_000.0)
    }
}
