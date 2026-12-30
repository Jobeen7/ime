package com.jobeen.ime.input.keyboard.key

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 退格左拖按字删除：位移→字数、字素切分、待删/剩余拆分、
 * 差量规划与手势状态机序列（慢拖／快拖／拖回／松手／取消／
 * 纵向让行／门控回拒）。容差 16、步进 18（px 口径直用 dp 数值）。
 */
class SwipeDeleteCharsTest {

    private fun machine() = SwipeDeleteMachine(
        tolerancePx = 16f, stepPx = 18f, cancelSlopPx = 8f,
    )

    @Test
    fun countByDisplacementOneCharPerStep() {
        assertEquals(0, swipeDeleteCount(0f, 16f, 18f))
        assertEquals(0, swipeDeleteCount(-16f, 16f, 18f))
        assertEquals(1, swipeDeleteCount(-17f, 16f, 18f))
        assertEquals(1, swipeDeleteCount(-33f, 16f, 18f))
        assertEquals(2, swipeDeleteCount(-34f, 16f, 18f))
        assertEquals(5, swipeDeleteCount(-100f, 16f, 18f))
        // 右拖不产生待删。
        assertEquals(0, swipeDeleteCount(80f, 16f, 18f))
    }

    @Test
    fun graphemeClustersKeepEmojiAndCombiningWhole() {
        // 家庭 ZWJ 组合、国旗、肤色、组合重音各为一字。
        val clusters = graphemeClusters("a👨‍👩‍👧🇨🇳👍🏽é中")
        assertEquals(listOf("a", "👨‍👩‍👧", "🇨🇳", "👍🏽", "é", "中"), clusters)
        assertEquals(emptyList<String>(), graphemeClusters(""))
    }

    @Test
    fun splitPendingDeleteSuffixAndClamp() {
        val clusters = graphemeClusters("你好世界")
        assertEquals("你好" to "世界", splitPendingDelete(clusters, 2))
        assertEquals("你好世界" to "", splitPendingDelete(clusters, 0))
        assertEquals("" to "你好世界", splitPendingDelete(clusters, 99))
        assertEquals("你好世界" to "", splitPendingDelete(clusters, -3))
    }

    @Test
    fun deltaDeleteAndRestoreByGraphemeLength() {
        val clusters = graphemeClusters("ab👍🏽c")
        // 加深 1→3：删 "b👍🏽" 的码元长。
        assertEquals(
            SwipeDeleteDelta.Delete("b👍🏽".length),
            swipeDeleteDelta(clusters, applied = 1, target = 3),
        )
        // 拖回 3→1：写回 "b👍🏽"。
        assertEquals(
            SwipeDeleteDelta.Restore("b👍🏽"),
            swipeDeleteDelta(clusters, applied = 3, target = 1),
        )
        assertEquals(
            SwipeDeleteDelta.None,
            swipeDeleteDelta(clusters, applied = 2, target = 2),
        )
        // 目标钳制到总字数。
        assertEquals(
            SwipeDeleteDelta.Delete("ab👍🏽c".length),
            swipeDeleteDelta(clusters, applied = 0, target = 99),
        )
    }

    @Test
    fun slowDragEntersUpdatesDragBackAndCommits() {
        val m = machine()
        m.onDown(200f, 50f)
        // 横向小移过 slop：先摘连发，不进入、不消费。
        var e = m.onMove(190f, 52f)
        assertTrue(e.cancelRepeat)
        assertNull(e.begin)
        assertFalse(e.consumed)
        // 过容差进入：第一档一字，消费手势。
        e = m.onMove(180f, 53f)
        assertEquals(1, e.begin)
        assertTrue(e.consumed)
        assertTrue(m.isActive)
        // 继续左拖逐档扩大。
        e = m.onMove(140f, 55f)
        assertEquals(3, e.update)
        // 拖回逐档缩回。
        e = m.onMove(165f, 54f)
        assertEquals(2, e.update)
        // 拖回容差内全恢复（0 字），仍在拖删态。
        e = m.onMove(195f, 52f)
        assertEquals(0, e.update)
        assertTrue(m.isActive)
        // 再拖出后松手确认当前段。
        m.onMove(160f, 53f)
        e = m.onUp(160f, 53f)
        assertEquals(2, e.commit)
        assertTrue(e.consumed)
    }

    @Test
    fun fastFlickBeginAndCommitAtUp() {
        val m = machine()
        m.onDown(200f, 50f)
        val e = m.onUp(120f, 55f)
        assertEquals(4, e.begin)
        assertEquals(4, e.commit)
        assertTrue(e.consumed)
    }

    @Test
    fun tapDoesNotEnter() {
        val m = machine()
        m.onDown(200f, 50f)
        val e = m.onUp(198f, 51f)
        assertNull(e.begin)
        assertNull(e.commit)
        assertFalse(e.consumed)
    }

    @Test
    fun verticalDominantLocksOutForUpDownSwipe() {
        val m = machine()
        m.onDown(200f, 50f)
        // 纵向占优过容差：锁死，后续左拖也不进。
        var e = m.onMove(195f, 20f)
        assertNull(e.begin)
        assertFalse(e.consumed)
        e = m.onMove(120f, 15f)
        assertNull(e.begin)
        assertFalse(m.isActive)
        e = m.onUp(120f, 15f)
        assertNull(e.commit)
        assertFalse(e.consumed)
    }

    @Test
    fun rightDragLocksOut() {
        val m = machine()
        m.onDown(100f, 50f)
        m.onMove(130f, 52f)
        val e = m.onMove(60f, 52f)
        assertNull(e.begin)
        assertFalse(m.isActive)
    }

    @Test
    fun cancelRestoresAndRejectKeepsOriginalBehavior() {
        val m = machine()
        m.onDown(200f, 50f)
        m.onMove(150f, 52f)
        assertTrue(m.isActive)
        val e = m.onCancel()
        assertTrue(e.cancelled)
        assertTrue(e.consumed)
        assertFalse(m.isActive)

        // 门控回拒：不再进入，后续移动与松手都不消费。
        val r = machine()
        r.onDown(200f, 50f)
        val begin = r.onMove(170f, 52f)
        assertEquals(1, begin.begin)
        r.onBeginRejected()
        assertFalse(r.isActive)
        val move = r.onMove(120f, 52f)
        assertNull(move.update)
        assertFalse(move.consumed)
        val up = r.onUp(120f, 52f)
        assertNull(up.commit)
        assertFalse(up.consumed)
    }

    @Test
    fun backspaceKeyCarriesSwipeDeleteBehavior() {
        val behaviors = backspaceKey().behaviors
        assertTrue(behaviors.any { it is KeyDef.Behavior.SwipeDeleteChars })
        // 原有行为保留：点按／连删／上滑清空／下滑撤销。
        assertTrue(behaviors.any { it is KeyDef.Behavior.Press })
        assertTrue(behaviors.any { it is KeyDef.Behavior.Repeat })
        val swipe = behaviors.filterIsInstance<KeyDef.Behavior.Swipe>().single()
        assertEquals(KeyboardAction.ClearAction, swipe.upAction)
        assertEquals(KeyboardAction.UndoAction, swipe.downAction)
    }

    /**
     * 主机侧接缝序列：状态机字数经差量规划作用到假宿主文本，
     * 慢拖删、拖回恢复、松手确认与取消全恢复的落点逐字核对。
     */
    @Test
    fun hostTextFollowsDragSequence() {
        var host = "你好，世界！hello"
        val clusters = graphemeClusters(host)
        var applied = 0
        fun applyTo(target: Int) {
            when (val delta = swipeDeleteDelta(clusters, applied, target)) {
                is SwipeDeleteDelta.Delete ->
                    host = host.dropLast(delta.charLength)
                is SwipeDeleteDelta.Restore -> host += delta.text
                SwipeDeleteDelta.None -> Unit
            }
            applied = target.coerceIn(0, clusters.size)
        }
        val m = machine()
        m.onDown(300f, 50f)
        m.onMove(280f, 52f).begin?.let(::applyTo)
        assertEquals("你好，世界！hell", host)
        m.onMove(230f, 54f).update?.let(::applyTo)
        assertEquals("你好，世界！h", host)
        // 拖回两档恢复。
        m.onMove(266f, 53f).update?.let(::applyTo)
        assertEquals("你好，世界！hel", host)
        // 取消全恢复。
        val cancel = m.onCancel()
        assertTrue(cancel.cancelled)
        applyTo(0)
        assertEquals("你好，世界！hello", host)
    }
}
