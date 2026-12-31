// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.input.keyboard.key

/**
 * 退格左拖宿主差量执行：宿主恒为「剩余普通文字＋红色组字待删段」。
 * 逐步检查返回值，部分失败时尽量修复回可知状态：
 * - 清旧组字失败：宿主未动，applied 不变；
 * - 差量删／恢复失败：把旧待删段写回红色组字，成功则 applied 不变；
 * - 写新红色组字失败：把新待删段以普通文字写回，成功则 applied=0
 *   （宿主为完整普通文字，后续调整从 0 走仍成立）；
 * - 修复也失败：返回 null，调用方清会话，不假装 applied 准确。
 */
internal object SwipeDeleteHostApplier {

    interface Host {
        fun clearComposing(): Boolean
        fun deleteBefore(charLength: Int): Boolean
        fun commit(text: String): Boolean
        fun setRedComposing(text: String): Boolean
    }

    /** 返回新的 applied；null 表示宿主状态不可知。 */
    fun apply(
        host: Host,
        clusters: List<String>,
        applied: Int,
        target: Int,
    ): Int? {
        val from = applied.coerceIn(0, clusters.size)
        val to = target.coerceIn(0, clusters.size)
        if (from == to) return from
        val pendingOld = splitPendingDelete(clusters, from).second
        if (from > 0 && !call { host.clearComposing() }) return from
        val deltaOk = when (val delta = swipeDeleteDelta(clusters, from, to)) {
            is SwipeDeleteDelta.Delete -> call { host.deleteBefore(delta.charLength) }
            is SwipeDeleteDelta.Restore -> call { host.commit(delta.text) }
            SwipeDeleteDelta.None -> true
        }
        if (!deltaOk) {
            // 宿主只剩剩余普通文字：旧待删段写回红色组字即恢复原状。
            return if (from == 0 || call { host.setRedComposing(pendingOld) }) {
                from
            } else {
                null
            }
        }
        if (to == 0) return 0
        val pendingNew = splitPendingDelete(clusters, to).second
        if (call { host.setRedComposing(pendingNew) }) return to
        // 红色组字写不进去：待删段以普通文字写回，宿主回到完整文本。
        return if (call { host.commit(pendingNew) }) 0 else null
    }

    private fun call(block: () -> Boolean): Boolean =
        runCatching(block).getOrDefault(false)
}
