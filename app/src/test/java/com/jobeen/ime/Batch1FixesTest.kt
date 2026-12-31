// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime

import com.jobeen.ime.base.speech.cloud.CloudTextSink
import com.jobeen.ime.base.speech.cloud.CloudVoiceSettle
import com.jobeen.ime.engine.data.OrderedResendGate
import com.jobeen.ime.engine.resourceSentinelOk
import com.jobeen.ime.engine.rime.data.userdict.WebDavSync
import com.jobeen.ime.engine.rime.data.userdict.decodeHrefStrictImpl
import com.jobeen.ime.input.InputFieldKey
import com.jobeen.ime.input.panel.commandRunAllowed
import com.jobeen.ime.input.keyboard.impl.composeGestureHandlers
import com.jobeen.ime.input.keyboard.key.CustomGestureView
import com.jobeen.ime.input.keyboard.key.KeyboardAction
import com.jobeen.ime.input.keyboard.key.SwipeDeleteHostApplier
import com.jobeen.ime.input.keyboard.key.SwipeDeleteMachine
import com.jobeen.ime.input.keyboard.key.swipeDeleteCount
import com.jobeen.ime.input.keyboard.window.clipSearchStripHeightPx
import com.jobeen.ime.input.keyboard.window.inlineAutofillHidesOnAction
import com.jobeen.ime.input.keyboard.window.swipeDeleteSelectionPoisoned
import com.jobeen.ime.input.orderInlineAutofillSlots
import java.io.File
import java.io.InterruptedIOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** v1.1.24 修复批 1 纯逻辑回归：队列顺序、左拖、门控、几何、同步小项。 */
class Batch1FixesTest {

    // L1：补投在飞时后续控制类不得超车，易变类自丢。
    @Test
    fun orderedResendGate_noOvertakeAndDroppableDrops() = runBlocking {
        val channel = Channel<String>(1)
        val scope = CoroutineScope(Dispatchers.Default.limitedParallelism(1))
        val gate = OrderedResendGate(channel, launch = { task ->
            scope.launch { task() }
        })
        assertTrue(gate.offer("a"))
        assertTrue(gate.offer("b")) // 满，转补投
        assertFalse(gate.offer("volatile", droppable = true))
        assertTrue(gate.offer("c")) // 补投在飞，排队不超车
        val received = withTimeout(5000) {
            listOf(channel.receive(), channel.receive(), channel.receive())
        }
        assertEquals(listOf("a", "b", "c"), received)
    }

    @Test
    fun orderedResendGate_closedChannelOnDrop() {
        val channel = Channel<String>(1)
        channel.close()
        val dropped = mutableListOf<String>()
        val gate = OrderedResendGate(
            channel,
            launch = { },
            onDrop = { dropped += it },
        )
        assertFalse(gate.offer("x"))
        assertEquals(listOf("x"), dropped)
    }

    // M3：左拖部分失败修复回可知状态。
    private class FakeHost(
        var clearOk: Boolean = true,
        var deleteOk: Boolean = true,
        var commitOk: Boolean = true,
        var redOk: Boolean = true,
    ) : SwipeDeleteHostApplier.Host {
        val calls = mutableListOf<String>()
        override fun clearComposing(): Boolean {
            calls += "clear"; return clearOk
        }
        override fun deleteBefore(charLength: Int): Boolean {
            calls += "delete$charLength"; return deleteOk
        }
        override fun commit(text: String): Boolean {
            calls += "commit:$text"; return commitOk
        }
        override fun setRedComposing(text: String): Boolean {
            calls += "red:$text"; return redOk
        }
    }

    @Test
    fun swipeDeleteApply_clearFailsKeepsApplied() {
        val host = FakeHost(clearOk = false)
        val result = SwipeDeleteHostApplier.apply(
            host, listOf("a", "b", "c"), applied = 1, target = 2,
        )
        assertEquals(1, result)
        assertEquals(listOf("clear"), host.calls)
    }

    @Test
    fun swipeDeleteApply_deltaFailsRestoresRed() {
        val host = FakeHost(deleteOk = false)
        val result = SwipeDeleteHostApplier.apply(
            host, listOf("a", "b", "c"), applied = 1, target = 2,
        )
        assertEquals(1, result)
        assertEquals(listOf("clear", "delete1", "red:c"), host.calls)
    }

    @Test
    fun swipeDeleteApply_redFailsCommitsPlain() {
        val host = FakeHost(redOk = false)
        val result = SwipeDeleteHostApplier.apply(
            host, listOf("a", "b", "c"), applied = 0, target = 2,
        )
        assertEquals(0, result)
        assertEquals(listOf("delete2", "red:bc", "commit:bc"), host.calls)
    }

    @Test
    fun swipeDeleteApply_repairFailsReturnsNull() {
        val host = FakeHost(redOk = false, commitOk = false)
        assertNull(
            SwipeDeleteHostApplier.apply(
                host, listOf("a", "b"), applied = 0, target = 1,
            ),
        )
    }

    // N5：count 上限与窗口回告后拖回立即恢复。
    @Test
    fun swipeDeleteCount_cappedAndLimited() {
        assertEquals(256, swipeDeleteCount(-100000f, 16f, 18f))
        val machine = SwipeDeleteMachine(16f, 18f, 8f)
        machine.onDown(500f, 0f)
        val begin = machine.onMove(300f, 0f)
        assertTrue(begin.begin != null)
        machine.limitCount(3)
        assertEquals(3, machine.count)
        // 拖回一档立即从 3 降，不留死区。
        val update = machine.onMove(500f - 16f - 18f * 2 - 1f, 0f)
        assertEquals(3, update.update ?: machine.count)
        val back = machine.onMove(500f - 16f - 18f - 1f, 0f)
        assertEquals(2, back.update)
    }

    // M1：Up 被消费后后续 handler 不跑；Cancel 不短路。
    @Test
    fun composeHandlers_upShortCircuitsCancelDoesNot() {
        val seen = mutableListOf<String>()
        val composed = composeGestureHandlers(
            listOf(
                { _: CustomGestureView.Event -> seen += "first"; true },
                { _: CustomGestureView.Event -> seen += "second"; true },
            ),
        )
        composed(
            CustomGestureView.Event(
                CustomGestureView.GestureType.Up, false, 0f, 0f, 0, 0, 0, 0,
            ),
        )
        assertEquals(listOf("first"), seen)
        seen.clear()
        composed(
            CustomGestureView.Event(
                CustomGestureView.GestureType.Cancel, false, 0f, 0f, 0, 0, 0, 0,
            ),
        )
        assertEquals(listOf("first", "second"), seen)
    }

    // N4：几何扣自动填充行高。
    @Test
    fun clipStripHeight_subtractsAutofill() {
        val without = clipSearchStripHeightPx(
            fullHeight = 2000, topReserve = 300, cHeight = 600,
            barH = 100, bPad = 20, bottomInset = 30, autofillH = 0,
        )
        val with = clipSearchStripHeightPx(
            fullHeight = 2000, topReserve = 300, cHeight = 600,
            barH = 100, bPad = 20, bottomInset = 30, autofillH = 100,
        )
        assertEquals(without - 100, with)
    }

    // N3：选区毒化判定。
    @Test
    fun swipeDeleteSelectionPoisoned_cases() {
        assertTrue(swipeDeleteSelectionPoisoned(1, 3, -1, -1, 0))
        assertTrue(swipeDeleteSelectionPoisoned(3, 3, -1, -1, 2))
        assertFalse(swipeDeleteSelectionPoisoned(3, 3, 1, 3, 2))
        assertFalse(swipeDeleteSelectionPoisoned(3, 3, -1, -1, 0))
    }

    // M7：命令字段绑定。
    @Test
    fun commandRunAllowed_cases() {
        val field = InputFieldKey("pkg", 1, 2, 3)
        assertTrue(commandRunAllowed(field, field, false, true))
        assertFalse(
            commandRunAllowed(field, InputFieldKey("pkg", 9, 2, 3), false, true),
        )
        assertFalse(commandRunAllowed(field, field, true, true))
        assertFalse(commandRunAllowed(field, field, false, false))
    }

    // L9：inflate 槽位原序 + 候选序号隐藏自动填充。
    @Test
    fun inlineAutofill_orderAndHide() {
        val ordered = orderInlineAutofillSlots(
            listOf("p1", null, "s1", "p2", "s2"),
            listOf(true, false, false, true, false),
        )
        assertEquals(listOf("p1", "p2"), ordered.first)
        assertEquals(listOf("s1", "s2"), ordered.second)
        assertTrue(
            inlineAutofillHidesOnAction(
                KeyboardAction.SelectCandidateIndexAction(0),
            ),
        )
    }

    // G2：空哨兵不算完整。
    @Test
    fun resourceSentinel_emptyIsNotOk() {
        val dir = java.nio.file.Files.createTempDirectory("batch1").toFile()
        val sentinel = File(dir, "default.yaml")
        assertFalse(resourceSentinelOk(sentinel))
        sentinel.writeText("")
        assertFalse(resourceSentinelOk(sentinel))
        sentinel.writeText("x")
        assertTrue(resourceSentinelOk(sentinel))
    }

    // L6：有句 id 时同前缀新句不误丢，同 id 迟到丢弃。
    @Test
    fun settle_sentenceIdDistinguishesSamePrefix() {
        val commits = mutableListOf<String>()
        val sink = object : CloudTextSink {
            override fun setPreview(text: String) = Unit
            override fun commit(text: String) {
                commits += text
            }
            override fun clearPreview() = Unit
        }
        val settle = CloudVoiceSettle(sink)
        settle.onFinal("你好", sentenceId = 0)
        settle.onFinal("你好", sentenceId = 0) // 迟到重发丢弃
        settle.onPartial("你好吗", sentenceId = 1) // 同前缀新句
        settle.onFinal("你好吗", sentenceId = 1)
        assertEquals(listOf("你好", "你好吗"), commits)
    }

    // L7：安全名门、严格解码、方案相对路径。
    @Test
    fun webdavSmallItems() {
        assertFalse(WebDavSync.isSafeDictName("a\u007fb"))
        assertFalse(WebDavSync.isSafeRemoteFile("a\u007f.txt"))
        assertFalse(WebDavSync.isSafeEntryName("a\u007f"))
        assertFalse(WebDavSync.isValidSchemeRel("./a.yaml"))
        assertFalse(WebDavSync.isValidSchemeRel("a\\b.yaml"))
        assertFalse(WebDavSync.isValidSchemeRel("a\u0001.yaml"))
        assertTrue(WebDavSync.isValidSchemeRel("sub/a.yaml"))
        assertNull(decodeHrefStrictImpl("%zz"))
        assertNull(decodeHrefStrictImpl("%ff%ff"))
        assertEquals("a b", decodeHrefStrictImpl("a%20b"))
        assertEquals("\uFFFD", decodeHrefStrictImpl("%ef%bf%bd"))
    }

    // G8：限速流中断中止读取。
    @Test
    fun throttledStream_interruptAborts() {
        val source = object : java.io.InputStream() {
            override fun read(): Int = 1
            override fun read(b: ByteArray, o: Int, l: Int): Int {
                b[o] = 1
                return 1
            }
        }
        // 速率极低：第一次读后等待被中断应抛 InterruptedIOException。
        val stream = WebDavSync.ThrottledInputStream(source, 1L)
        val thread = Thread {
            try {
                // 先读满触发长等待
                repeat(100) { stream.read() }
                fail("should abort on interrupt")
            } catch (e: InterruptedIOException) {
                // expected
            }
        }
        thread.start()
        Thread.sleep(100)
        thread.interrupt()
        thread.join(3000)
        assertFalse(thread.isAlive)
    }
}
