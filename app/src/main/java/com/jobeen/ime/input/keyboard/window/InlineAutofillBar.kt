package com.jobeen.ime.input.keyboard.window

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.jobeen.ime.input.keyboard.key.KeyboardAction

/**
 * 内联自动填充条区是否显示（纯函数，供 JVM 测试）：
 * 收到非空建议、用户未组字、输入会话有效时才显示；任一条件不满足即隐藏，
 * 隐藏后自动填充行收起，工具栏回到原位，条区视图本身从不 GONE。
 */
internal fun inlineAutofillShouldShow(
    hasSuggestions: Boolean,
    isComposing: Boolean,
    fieldActive: Boolean,
): Boolean = hasSuggestions && !isComposing && fieldActive

/** 内联自动填充新建议到达时的处置（纯函数，供 JVM 测试）。 */
internal enum class InlineAutofillArrival {
    /** 门控通过，显示胶囊。 */
    SHOW,
    /** 空列表到达（R-1）：清待重放缓存并隐藏旧胶囊，不让过期内容残留。 */
    HIDE,
    /** 组字中且会话有效（R-2）：暂存建议，组字结束时重放一次。 */
    CACHE,
    /** 其余拦掉（会话无效等）：直接丢弃，不缓存。 */
    DISCARD,
}

/**
 * 新建议到达时如何处置（纯函数，供 JVM 测试）：空列表 → HIDE；
 * 门控通过 → SHOW；组字中且会话有效 → CACHE；其余拦掉 → DISCARD。
 */
internal fun inlineAutofillArrival(
    hasSuggestions: Boolean,
    isComposing: Boolean,
    fieldActive: Boolean,
): InlineAutofillArrival = when {
    !hasSuggestions -> InlineAutofillArrival.HIDE
    inlineAutofillShouldShow(hasSuggestions, isComposing, fieldActive) ->
        InlineAutofillArrival.SHOW
    isComposing && fieldActive -> InlineAutofillArrival.CACHE
    else -> InlineAutofillArrival.DISCARD
}

/**
 * 组字结束时是否重放缓存的建议（纯函数，供 JVM 测试）：有缓存且输入
 * 会话仍有效时才重放；会话已失效则丢弃缓存。
 */
internal fun inlineAutofillShouldReplay(
    hasPending: Boolean,
    fieldActive: Boolean,
): Boolean = hasPending && fieldActive

/**
 * 用户实际打字是否隐藏内联自动填充覆盖层（纯函数，供 JVM 测试）：
 * 密码框强制英文直输不产生组字，开始组字的隐藏触发永不来，覆盖层
 * 会整会话盖住工具栏；故提交／删除类动作（字母数字符号直输、退格、
 * 空格、回车、粘贴剪切、撤销重做等）一律隐藏，与开始组字同口径。
 * 切布局／上档／移光标等非打字动作不隐藏，用户仍可点胶囊；
 * combine 本身不判，子动作逐个分发时各自判定。穷举密封类：
 * 新增动作漏判直接编译不过，不靠记得补。
 */
internal fun inlineAutofillHidesOnAction(action: KeyboardAction): Boolean = when (action) {
    is KeyboardAction.KeyCodeAction,
    is KeyboardAction.KeySequenceAction,
    is KeyboardAction.ClearAction,
    is KeyboardAction.CommitAction,
    is KeyboardAction.BackspaceAction,
    is KeyboardAction.SwipeDeleteCharsAction,
    is KeyboardAction.ReturnAction,
    is KeyboardAction.SpaceAction,
    is KeyboardAction.MultiReturnAction,
    is KeyboardAction.UndoAction,
    is KeyboardAction.RedoAction,
    is KeyboardAction.HostUndoAction,
    is KeyboardAction.HostRedoAction,
    is KeyboardAction.LiteralCommitAction,
    is KeyboardAction.DeleteForwardAction,
    is KeyboardAction.DeleteTextAction,
    is KeyboardAction.SendKeysAction,
    is KeyboardAction.AppKeyEventAction,
    is KeyboardAction.SnippetAction,
    is KeyboardAction.SelectCandidateIndexAction -> true
    is KeyboardAction.ClipboardAction ->
        action.kind == KeyboardAction.ClipboardAction.Kind.PASTE ||
            action.kind == KeyboardAction.ClipboardAction.Kind.CUT
    is KeyboardAction.SelectCandidatePinYin,
    is KeyboardAction.PageCandidatesAction,
    is KeyboardAction.CapsAction,
    is KeyboardAction.LayoutSwitchAction,
    is KeyboardAction.SwitchKeyboardTypeAction,
    is KeyboardAction.ResumeAction,
    is KeyboardAction.CursorMoveAction,
    is KeyboardAction.LangSwitchAction,
    is KeyboardAction.ToggleAsciiModeAction,
    is KeyboardAction.BoardCommitReturnAction,
    is KeyboardAction.RotateSchema,
    is KeyboardAction.SwitchSchemaByValue,
    is KeyboardAction.SelectSchema,
    is KeyboardAction.ShowInputMethodPickerAction,
    is KeyboardAction.VoiceInputAction,
    is KeyboardAction.StopVoiceInputAction,
    is KeyboardAction.VoiceDragPosition,
    is KeyboardAction.VoiceDragUp,
    is KeyboardAction.OpenSystemImePickerAction,
    is KeyboardAction.HideKeyboardAction,
    is KeyboardAction.CombineAction,
    is KeyboardAction.OpenUrlAction,
    is KeyboardAction.NoOpAction,
    is KeyboardAction.SettingsAction,
    is KeyboardAction.OpenSymbolBarSettingsAction,
    is KeyboardAction.SystemSettingsAction,
    is KeyboardAction.ReturnPrimaryAction,
    is KeyboardAction.ReturnLastAction,
    is KeyboardAction.SelectAllAction,
    is KeyboardAction.ShowPasteboardAction,
    is KeyboardAction.ShowPerformanceAction,
    is KeyboardAction.SubCollectionPageUpAction,
    is KeyboardAction.SubCollectionPageDownAction,
    is KeyboardAction.ToggleTraditionalAction,
    is KeyboardAction.ToggleEmbeddedInputAction,
    is KeyboardAction.RimeDeployAction,
    is KeyboardAction.RimeSyncAction,
    is KeyboardAction.ShowPhraseViewAction,
    is KeyboardAction.CandidatesBarToggleAction,
    is KeyboardAction.KeyboardMenuAction,
    is KeyboardAction.ToggleSymbolBarAction,
    is KeyboardAction.ToggleCommandViewAction,
    is KeyboardAction.ToggleRimeOptionAction,
    is KeyboardAction.DelayAction,
    is KeyboardAction.MomentaryShiftAction,
    is KeyboardAction.PanelShortcutAction -> false
}

/** 条区各行顶边（纯函数，供 JVM 测试）。 */
internal data class StripRowTops(
    val autofillTop: Int,
    val autofillHeight: Int,
    val toolbarTop: Int,
    val keyboardTop: Int,
)

/**
 * 自动填充行与工具栏行几何：自动填充显示时独占工具栏上方一行
 * （高同条高），工具栏整条下移、键盘再下移，窗口总高相应拉高；
 * 点开密码框工具栏整条可见可点，不再被胶囊整条盖住。隐藏时
 * 自动填充行高为零，几何与无自动填充时一致。
 */
internal fun stripRowTops(baseTop: Int, barH: Int, autofillVisible: Boolean): StripRowTops {
    val autofillHeight = if (autofillVisible) barH else 0
    val toolbarTop = baseTop + autofillHeight
    return StripRowTops(baseTop, autofillHeight, toolbarTop, toolbarTop + barH)
}

/**
 * 内联自动填充（Android 11+ IME Inline Autofill）条区覆盖层。
 *
 * 与 JIME 已有「内联建议」（PreeditPinner 幽灵文本）是两个功能：这里显示的是
 * 密码管理器给出的 InlineContentView 胶囊，点击由系统直接填入，绝不走
 * commitText、绝不进用户词库；胶囊由密码管理器进程渲染，输入法只拿到视图句柄。
 *
 * 布局：独占工具栏上方一行（见 stripRowTops），父层按条高精确度量；
 * 本层默认 GONE，显示时才参与度量／布局，工具栏整条下移不被盖。内容分两区：横向滚动的胶囊行、
 * 右固定槽（pinned 建议，如密码管理器归属 chip）；固定槽有内容时给滚动区
 * 留出等宽右 padding，避免胶囊滑到固定槽下面。
 */
internal class InlineAutofillBar(context: Context) : FrameLayout(context) {

    private val chipScroll = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
    }
    private val chipRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val pinnedRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    init {
        visibility = View.GONE
        chipScroll.addView(
            chipRow,
            LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        addView(
            chipScroll,
            LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        val pinnedParams = LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        pinnedParams.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        addView(pinnedRow, pinnedParams)
    }

    /** 替换全部胶囊（调用方已在主线程；空列表时调用方应直接 hide，不走这里）。 */
    fun setSuggestions(pinned: List<View>, scrollable: List<View>) {
        chipRow.removeAllViews()
        pinnedRow.removeAllViews()
        // 胶囊定高 40dp、垂直居中（条高 48dp）：不定高时
        // InlineContentView 按内容度量，背景被压扁、文字图标溢出
        // 胶囊（2026-12-26 真机截图「错位」）。
        val chipH = (CHIP_HEIGHT_DP * resources.displayMetrics.density).toInt()
        val gap = (8 * resources.displayMetrics.density).toInt()
        scrollable.forEach {
            chipRow.addView(
                it,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, chipH,
                ).apply { marginStart = gap },
            )
        }
        pinned.forEach {
            pinnedRow.addView(
                it,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, chipH,
                ).apply { marginEnd = gap },
            )
        }
        pinnedRow.measure(
            MeasureSpec.UNSPECIFIED,
            MeasureSpec.UNSPECIFIED,
        )
        chipScroll.setPadding(0, 0, pinnedRow.measuredWidth, 0)
    }

    companion object {
        /** 内联胶囊高度（dp）：条高 48dp 内上下各留 4dp。 */
        const val CHIP_HEIGHT_DP = 40
    }

    /** 清空胶囊并释放视图（InlineContentView 随 detach 由框架回收）。 */
    fun clear() {
        chipRow.removeAllViews()
        pinnedRow.removeAllViews()
        chipScroll.setPadding(0, 0, 0, 0)
    }
}
