// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.engine.rime.behavior

import com.jobeen.ime.engine.rime.core.IRimeJob
import com.jobeen.ime.engine.rime.core.RimeApi
import com.jobeen.ime.skin.perf.PerfMonitor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.lang.reflect.Proxy

/**
 * 序列键路径的 KEY_RIME_QUEUE 排队语义：九宫格数字键与 26 键字母键都走
 * KeySequenceAction → SequenceEvent → InputString 行为；分发侧入队点在
 * RimeEngine.processKeyInternal 的序列分支（测试以 noteRimeQueued()
 * 模拟该分发点——processKeyInternal 需引擎实例，无 JVM 缝直驱），
 * 执行侧出队点在 InputString.invoke() 的 sendJob 体首行（本测试真实驱动）。
 * 假 job 同步执行 block；RimeApi 用 Proxy 给默认返回值（block 里只调
 * noteRimeDequeued() 与 simulateKeySequence()，后者返回 false 即可）。
 */
class InputStringRimeQueueTest {

    /** 同步执行 block 的假 job（只跑 block，不投递引擎）。 */
    private class ExecutingJob : IRimeJob {
        override fun sendJob(block: suspend RimeApi.() -> Unit) {
            runBlocking { block(ProxyRimeApi) }
        }

        override suspend fun <T> awaitJob(defaultValue: T, block: suspend RimeApi.() -> T): T =
            defaultValue
    }

    companion object {
        private val ProxyRimeApi: RimeApi = Proxy.newProxyInstance(
            RimeApi::class.java.classLoader,
            arrayOf(RimeApi::class.java),
        ) { _, method, _ ->
            // simulateKeySequence 是挂起函数，JVM 返回类型为 Object；
            // block 里只调它，返回 false 即可（返回值被丢弃）。
            if (method.name == "simulateKeySequence") {
                false
            } else {
                when (method.returnType) {
                    Boolean::class.javaPrimitiveType -> false
                    Int::class.javaPrimitiveType -> 0
                    Long::class.javaPrimitiveType -> 0L
                    Float::class.javaPrimitiveType -> 0f
                    Double::class.javaPrimitiveType -> 0.0
                    Unit::class.java -> Unit
                    else -> null
                }
            }
        } as RimeApi
    }

    @Test
    fun t9DigitKey_sequencePathRecordsRimeQueue() {
        // 九宫格数字键：mixedAlphabetKey → KeySequenceAction(digit)。
        PerfMonitor.resetForTest()
        var now = 2000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.setDiagnosticEnabled(true)
        PerfMonitor.noteRimeQueued()
        now = 2012L
        val behavior = InputString("2")
        behavior.withRimeJob(ExecutingJob())
        behavior.invoke()
        val agg = PerfMonitor.aggregates()[PerfMonitor.Event.KEY_RIME_QUEUE]
        assertNotNull(agg)
        assertEquals(1L, agg!!.count)
        assertEquals(12L, agg.max)
    }

    @Test
    fun qwertyLetterKey_sequencePathRecordsRimeQueue() {
        // 26 键字母键同样走 KeySequenceAction → InputString("a")。
        PerfMonitor.resetForTest()
        var now = 3000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.setDiagnosticEnabled(true)
        PerfMonitor.noteRimeQueued()
        now = 3007L
        val behavior = InputString("a")
        behavior.withRimeJob(ExecutingJob())
        behavior.invoke()
        val agg = PerfMonitor.aggregates()[PerfMonitor.Event.KEY_RIME_QUEUE]
        assertNotNull(agg)
        assertEquals(1L, agg!!.count)
        assertEquals(7L, agg.max)
    }
}
