package com.jobeen.ime.engine.rime.behavior

import com.jobeen.ime.engine.behavior.InputString

class InputString(override val sequence: String) : InputString(sequence), RimeBehavior by RimeBehavior.Impl() {
    override fun invoke() {
        job?.sendJob {
            // 细化探针（2026-12-09）：rime 作业终点，reduce→rime-main 执行的等待。
            com.jobeen.ime.skin.perf.PerfMonitor.noteRimeDequeued()
            simulateKeySequence(sequence)
        }
    }
}
