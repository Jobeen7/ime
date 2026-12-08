// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing

/**
 * 动效常量，逐个取自 上游 cae9a435：
 * - 面板进出场：`lib/popup.dart:71-75`（open 450／dismiss 500／shrink 200）、
 *   `:138-146`（dwell 400、420、340）、`:1681-1687`（easeOutCubic，入场错峰 Interval(0.3,1,easeOut)）。
 * - 弹窗：`lib/dialog.dart:35-39`（alert 404、次级 275）。
 * - 列表增删：`lib/animated_entries.dart:133-134`（fade Interval(0.5,1)、size easeInOutCubic）。
 * - 显隐：`lib/animated_visibility.dart:6,73`（300ms、standardDecelerate）。
 * 数值不自己编，改这里等于改 上游 的时长。
 * 例外：TabFadeMs=300 与两档缓动统一（见 [TabEasing]），是 2026-12-08
 * 用户令“小位移+淡入”改的，不再是上游值，偏离记在各常量注释里。
 */
object PrismMotion {
    /**
     * 主题切换交叉淡入时长：Flutter 的 `kThemeAnimationDuration`＝200ms，
     * 与 上游 `lib/theme_cross_fade.dart` 的默认 duration 一致。
     */
    const val ThemeFadeMs = 200

    /** 底栏选中胶囊平移：上游 navigation_dock 的 300ms easeOutCubic。 */
    const val DockMs = 300

    /**
     * 页签切换（滑动档）：`home.dart:327` `_pageController.animateToPage(index,
     * duration: kTabScrollDuration, curve: Curves.easeOut)`。
     * kTabScrollDuration 是 Flutter 常量 300ms，时长仍是上游值；
     * 曲线 2026-12-08 后为 EaseOutCubic（两档统一，见 [TabEasing]）。
     */
    const val TabSlideMs = 300

    /**
     * 页签切换（淡入档）：`prism_ui/lib/motion.dart:7-8`
     * `fadeTabDuration = 220ms`、`fadeTabCurve = Curves.easeInOut`。
     *
     * 偏离上游：2026-12-08 用户令“小位移+淡入”，时长 220ms → 300ms、
     * 曲线 easeInOut → EaseOutCubic（两档统一，见 [TabEasing]），
     * 与底栏胶囊同一时长同一曲线。
     */
    const val TabFadeMs = 300

    /** 弹出面板展开。 */
    const val PopupOpenMs = 450

    /** 弹出面板收起（比展开长，收的尾巴不抢戏）。 */
    const val PopupDismissMs = 500

    /** 按下后回缩。 */
    const val PopupShrinkMs = 200

    /** 面板驻留后才允许下一次触发。 */
    const val PopupDwellMs = 400

    /** 面板内次级元素展开／收起。 */
    const val PopupInnerMs = 420

    /** 面板内次级元素快速档。 */
    const val PopupInnerFastMs = 340

    /** 弹窗（alert）进出场。 */
    const val DialogMs = 404

    /** 弹窗内次级动效。 */
    const val DialogSecondaryMs = 275

    /** 列表项增删。 */
    const val EntryMs = 300

    /** 通用显隐。 */
    const val VisibilityMs = 300

    /** 上游 的 easeOutCubic；Compose 的对应曲线。 */
    val EaseOutCubic: Easing = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f)

    /** `Curves.easeOut` = Cubic(0.0, 0.0, 0.58, 1.0)。2026-12-08 前页签滑动档用的就是它，之后两档统一用 [TabEasing]；本常量保留为上游 token（测试仍断言其曲线）。 */
    val EaseOut: Easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)

    /** `Curves.easeInOut` = Cubic(0.42, 0.0, 0.58, 1.0)。2026-12-08 前页签淡入档用的就是它，之后两档统一用 [TabEasing]；本常量保留为上游 token（测试仍断言其曲线）。 */
    val EaseInOut: Easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

    /** 入场错峰：Interval(0.3, 1, curve: easeOut) 折算的起始比例。 */
    const val EnterStaggerStart = 0.3f

    // ---- 页签切换“小位移+淡入”（2026-12-08 用户令改） ----

    /**
     * 页签切换共用缓动：滑动档与淡入档都用 EaseOutCubic，与底栏胶囊
     * 同一条曲线（DockMs 300ms easeOutCubic），页和胶囊像一个动作。
     * 两档原来各用各的（滑动 easeOut、淡入 easeInOut）。
     */
    val TabEasing: Easing = EaseOutCubic

    /**
     * 页签切换滑动档位移系数：位移 = (1-progress) * 屏宽 * 系数 * 方向。
     * 0.34 → 0.12：位移只够指明方向就行（better-motion），0.34 屏宽
     * 的大扫读起来是“跳一下再滑”。
     */
    const val TabSlideOffsetFraction = 0.12f

    /**
     * 页签切换滑动档起步透明度：0.6 → 1（淡入）。0.6 安全的理由见
     * ImeActivity 页签切换段注释：淡的只是 Content() 这一层，极光背景
     * 是同层先画的兄弟节点、底色全不透明，半透明时透出的是极光、
     * 不是下面窗口。
     */
    const val TabSlideStartAlpha = 0.6f

    /** 页签切换滑动档透明度：progress 0 → 起步值，1 → 1。 */
    fun tabSlideAlpha(progress: Float): Float =
        TabSlideStartAlpha + (1f - TabSlideStartAlpha) * progress

    /** 页签切换滑动档横向位移（dp 数值）：起步 0.12 屏宽，到位 0；方向反向时位移反向。 */
    fun tabSlideOffsetX(progress: Float, pageWidthDp: Float, direction: Int): Float =
        (1f - progress) * pageWidthDp * TabSlideOffsetFraction * direction
}
