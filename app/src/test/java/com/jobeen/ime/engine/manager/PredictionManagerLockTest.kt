// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.engine.manager

import android.content.ContextWrapper
import com.jobeen.ime.base.marisa.Prediction
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P1-1：预测锁改设计（方向 A：锁不动，建模型移出锁）的并发单测。
 *
 * 缝：PredictionManager(modelFactory) 构造注入＋predictionForTest()。
 * 假工厂返回未加载的标记 Prediction（构造不碰 native；
 * predictNextWords 因 isLoaded() 为假直接返空；destroy() 因指针为 0
 * 是空操作——均可在 host 跑）。
 *
 * 红态说明：本项引入测试缝，测试先行时编译即失败（缝不存在）——
 * 此即红态。T1 在旧设计下若能跑会超时失败（加载持锁堵查询），但旧
 * 设计无缝、测例无法编译，故红态以编译失败为准。
 */
class PredictionManagerLockTest {

    private class FakeContext : ContextWrapper(null)

    private class FakeModelFactory : PredictionManager.ModelFactory {
        var marker: Prediction = Prediction(File("/nonexistent.marisa"))
        var gate: CompletableDeferred<Unit>? = null
        var started: CompletableDeferred<Unit>? = null
        var buildCalls = 0

        override suspend fun build(
            modelDir: File,
            sharedDataDir: File,
            language: String?,
        ): PredictionManager.BuiltModels {
            buildCalls++
            started?.complete(Unit)
            gate?.await()
            return PredictionManager.BuiltModels(marker, null)
        }
    }

    private val dir = File("/nonexistent-dir")

    @Test
    fun loadDoesNotBlockQuery() = runBlocking {
        val factory = FakeModelFactory()
        val manager = PredictionManager(FakeContext(), factory)

        // 先快装标记 P1。
        val p1 = Prediction(File("/nonexistent-1.marisa"))
        factory.marker = p1
        manager.loadModels(dir, dir, null)
        assertSame(p1, manager.predictionForTest())

        // 门闩控速的慢加载（建 P2），门闩关闭期间并发查询。
        val p2 = Prediction(File("/nonexistent-2.marisa"))
        factory.marker = p2
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        factory.gate = gate
        factory.started = started
        val loading = async { manager.loadModels(dir, dir, null) }
        started.await() // 加载已进入构造步（锁外）

        // 旧设计：加载全程持锁，查询堵在 mutex 上直至门闩放行、
        // withTimeout 触发；新设计：查询立即完成（用旧标记 P1）。
        val result = withTimeout(5_000) { manager.makePredictions("你好") }
        assertTrue(result.isEmpty())
        assertFalse(loading.isCompleted)
        assertSame(p1, manager.predictionForTest())

        gate.complete(Unit)
        loading.join()
        assertSame(p2, manager.predictionForTest())
    }

    @Test
    fun destroyDuringLoad_leavesNoModel() = runBlocking {
        val factory = FakeModelFactory()
        val manager = PredictionManager(FakeContext(), factory)

        val p1 = Prediction(File("/nonexistent-1.marisa"))
        factory.marker = p1
        manager.loadModels(dir, dir, null)
        assertSame(p1, manager.predictionForTest())

        val p2 = Prediction(File("/nonexistent-2.marisa"))
        factory.marker = p2
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        factory.gate = gate
        factory.started = started
        val loading = async { manager.loadModels(dir, dir, null) }
        started.await() // 加载已进入构造步（锁外）
        manager.destroy()
        gate.complete(Unit)
        loading.join()

        // E-L5：构造期间被销毁，新模型随即销毁、旧模型同样销毁、不赋值。
        assertNull(manager.predictionForTest())
        assertTrue(manager.makePredictions("你好").isEmpty())
    }

    @Test
    fun destroyThenLoad_doesNotResurrect() = runBlocking {
        val factory = FakeModelFactory()
        val manager = PredictionManager(FakeContext(), factory)
        manager.destroy()

        factory.marker = Prediction(File("/nonexistent-1.marisa"))
        manager.loadModels(dir, dir, null)
        assertNull(manager.predictionForTest())
        assertTrue(manager.makePredictions("你好").isEmpty())
        // 快捷路径：已销毁不白建模型。
        assertEquals(0, factory.buildCalls)
    }

    @Test
    fun staleLoadDoesNotOverwriteNewerLoad() = runBlocking {
        // 模型加载移出 jobs 队列后两轮可并发构造：先发起的旧轮
        // 后完成也不许覆盖新轮（代次守卫）。
        val factory = FakeModelFactory()
        val manager = PredictionManager(FakeContext(), factory)

        // 旧轮：门闩控速，构造中挂起。
        val oldMarker = Prediction(File("/nonexistent-old.marisa"))
        factory.marker = oldMarker
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        factory.gate = gate
        factory.started = started
        val staleLoading = async { manager.loadModels(dir, dir, null) }
        started.await()

        // 新轮：无门闩，先完成并赋值。注意假工厂 marker 在
        // build 返回时读——旧轮放行后读到的也是新 marker，
        // 故先把 marker 切到新轮、等新轮赋值，再切回旧 marker
        // 放行旧轮，模拟旧构造产物后到。
        val newMarker = Prediction(File("/nonexistent-new.marisa"))
        factory.marker = newMarker
        factory.gate = null
        manager.loadModels(dir, dir, null)
        assertSame(newMarker, manager.predictionForTest())

        factory.marker = oldMarker
        gate.complete(Unit)
        staleLoading.join()
        assertSame(newMarker, manager.predictionForTest())
    }

    @Test
    fun destroyDuringQuery_completesWithoutCrash() = runBlocking {
        // 烟雾级：竞态窗口小，循环 50 次提命中率；只断言两者都完成、
        // 无异常，不定言特定交错后的终态（destroy() 在查询持锁时
        // tryLock 失败会跳过销毁——现设计既有行为，见设计文档）。
        repeat(50) {
            val factory = FakeModelFactory()
            val manager = PredictionManager(FakeContext(), factory)
            factory.marker = Prediction(File("/nonexistent.marisa"))
            manager.loadModels(dir, dir, null)
            val query = async { manager.makePredictions("你好") }
            val destroying = async { manager.destroy() }
            query.await()
            destroying.await()
        }
    }
}
