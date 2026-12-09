package com.jobeen.ime.engine.rime.behavior

import com.jobeen.ime.engine.behavior.InputKey
import com.jobeen.ime.engine.rime.core.KeyMapping

class InputKey(
    override val code: Int, override val modifiers: Int, override val isVirtual: Boolean
) : InputKey(code, modifiers, isVirtual), RimeBehavior by RimeBehavior.Impl() {
    override fun invoke() {
        val kcode = KeyMapping.keyCodeToVal(code = code)
        job?.sendJob {
            // 细化探针（2026-12-09）：rime 作业终点，reduce→rime-main 执行的等待。
            com.jobeen.ime.skin.perf.PerfMonitor.noteRimeDequeued()
            processKey(kcode, modifiers.toUInt(), isVirtual)
        }
    }
}
