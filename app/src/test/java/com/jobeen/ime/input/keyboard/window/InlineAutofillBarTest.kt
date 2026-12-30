package com.jobeen.ime.input.keyboard.window

import com.jobeen.ime.input.keyboard.key.KeyboardAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 内联自动填充状态机与分区（纯函数）：条区覆盖层本身是 ViewGroup，
 * 在 JVM 存根上无法实例化，故只测决策与分区；挂载／度量／布局走
 * assembleDebug 编译证明＋真机验证。
 */
class InlineAutofillBarTest {

    @Test
    fun show_requiresSuggestionsAndIdleAndActiveField() {
        assertTrue(inlineAutofillShouldShow(true, false, true))
        assertFalse(inlineAutofillShouldShow(false, false, true))
        assertFalse(inlineAutofillShouldShow(true, true, true))
        assertFalse(inlineAutofillShouldShow(true, false, false))
        assertFalse(inlineAutofillShouldShow(false, true, false))
    }

    // R-1：空到达 → hide（清缓存并隐藏旧胶囊），与组字／会话状态无关。
    @Test
    fun arrival_emptyList_hides() {
        assertEquals(InlineAutofillArrival.HIDE, inlineAutofillArrival(false, false, true))
        assertEquals(InlineAutofillArrival.HIDE, inlineAutofillArrival(false, true, true))
        assertEquals(InlineAutofillArrival.HIDE, inlineAutofillArrival(false, false, false))
        assertEquals(InlineAutofillArrival.HIDE, inlineAutofillArrival(false, true, false))
    }

    // R-2 边角（空响应清缓存）：组字中已缓存建议、随后收到服务空响应时，
    // 空到达仍判 HIDE——服务侧空响应现走 showInlineAutofill(空, 空)，
    // HIDE 分支先清待重放缓存再隐藏，组字结束时不再重放过期建议。
    // 只看组字中＋会话有效这一条边角组合，其余组合见 arrival_emptyList_hides。
    @Test
    fun arrival_emptyResponseWhileComposing_hidesSoPendingCacheIsCleared() {
        assertEquals(InlineAutofillArrival.HIDE, inlineAutofillArrival(false, true, true))
    }

    // R-2：非空到达且门控通过 → 显示。
    @Test
    fun arrival_idleAndActive_shows() {
        assertEquals(InlineAutofillArrival.SHOW, inlineAutofillArrival(true, false, true))
    }

    // R-2：组字拦掉（非空＋组字中＋会话有效）→ 缓存，组字结束重放。
    @Test
    fun arrival_composingAndActive_caches() {
        assertEquals(InlineAutofillArrival.CACHE, inlineAutofillArrival(true, true, true))
    }

    // R-2：会话无效拦掉 → 丢弃，不缓存（组字与否都一样）。
    @Test
    fun arrival_fieldInactive_discards() {
        assertEquals(InlineAutofillArrival.DISCARD, inlineAutofillArrival(true, true, false))
        assertEquals(InlineAutofillArrival.DISCARD, inlineAutofillArrival(true, false, false))
    }

    // R-2 重放：有缓存且会话有效 → 重放；任一不满足 → 丢弃。
    @Test
    fun replay_onlyWithPendingAndActiveField() {
        assertTrue(inlineAutofillShouldReplay(true, true))
        assertFalse(inlineAutofillShouldReplay(true, false))
        assertFalse(inlineAutofillShouldReplay(false, true))
        assertFalse(inlineAutofillShouldReplay(false, false))
    }

    // 直输隐藏：密码框强制英文直输不产生组字，开始组字的隐藏触发
    // 永不来；用户实际打字（提交／删除类动作）即隐藏覆盖层恢复
    // 工具栏，与开始组字隐藏同口径。逐项钉全部直输路径。
    @Test
    fun hidesOnAction_directInputActions_hide() {
        val direct = listOf(
            KeyboardAction.KeyCodeAction(29),
            KeyboardAction.KeySequenceAction("a"),
            KeyboardAction.CommitAction("a"),
            KeyboardAction.LiteralCommitAction("1"),
            KeyboardAction.SnippetAction("2026"),
            KeyboardAction.BackspaceAction,
            KeyboardAction.DeleteForwardAction,
            KeyboardAction.DeleteTextAction,
            KeyboardAction.ClearAction,
            KeyboardAction.SpaceAction,
            KeyboardAction.ReturnAction(),
            KeyboardAction.MultiReturnAction("GO"),
            KeyboardAction.SendKeysAction(listOf(KeyboardAction.SendKeyCombo(29))),
            KeyboardAction.AppKeyEventAction(61),
            KeyboardAction.UndoAction,
            KeyboardAction.RedoAction,
            KeyboardAction.HostUndoAction,
            KeyboardAction.HostRedoAction,
            KeyboardAction.ClipboardAction(KeyboardAction.ClipboardAction.Kind.PASTE),
            KeyboardAction.ClipboardAction(KeyboardAction.ClipboardAction.Kind.CUT),
        )
        direct.forEach { assertTrue("$it", inlineAutofillHidesOnAction(it)) }
    }

    // 非打字动作不隐藏：切布局／上档／移光标等之后用户仍可点胶囊；
    // combine 本身不判，子动作逐个分发时各自判定。
    @Test
    fun hidesOnAction_nonInputActions_keep() {
        val keep = listOf(
            KeyboardAction.CapsAction,
            KeyboardAction.LayoutSwitchAction("symbols"),
            KeyboardAction.SwitchKeyboardTypeAction("symbols"),
            KeyboardAction.ResumeAction,
            KeyboardAction.CursorMoveAction(-1),
            KeyboardAction.LangSwitchAction,
            KeyboardAction.ToggleAsciiModeAction,
            KeyboardAction.SelectAllAction,
            KeyboardAction.ClipboardAction(KeyboardAction.ClipboardAction.Kind.COPY),
            KeyboardAction.ClipboardAction(KeyboardAction.ClipboardAction.Kind.CLEAR),
            KeyboardAction.CombineAction(listOf(KeyboardAction.CommitAction("a"))),
            KeyboardAction.NoOpAction,
            KeyboardAction.MomentaryShiftAction,
            KeyboardAction.DelayAction(10),
        )
        keep.forEach { assertFalse("$it", inlineAutofillHidesOnAction(it)) }
    }

    // 点开密码框：自动填充独占工具栏上方一行，工具栏整条下移可见，
    // 不再与工具栏同矩形整条覆盖；隐藏时几何与无自动填充时一致。
    @Test
    fun stripRows_autofillVisible_toolbarBelowAutofillRow() {
        val rows = stripRowTops(baseTop = 100, barH = 48, autofillVisible = true)
        assertEquals(100, rows.autofillTop)
        assertEquals(48, rows.autofillHeight)
        assertEquals(148, rows.toolbarTop)
        assertEquals(196, rows.keyboardTop)
    }

    @Test
    fun stripRows_autofillHidden_toolbarAtBase() {
        val rows = stripRowTops(baseTop = 100, barH = 48, autofillVisible = false)
        assertEquals(0, rows.autofillHeight)
        assertEquals(100, rows.toolbarTop)
        assertEquals(148, rows.keyboardTop)
    }
}
