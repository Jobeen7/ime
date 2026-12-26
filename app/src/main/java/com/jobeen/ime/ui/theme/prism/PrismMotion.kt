// SPDX-License-Identifier: GPL-3.0-only

package com.jobeen.ime.ui.theme.prism

import android.animation.ValueAnimator
import android.os.Build
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing

/**
 * 动效常量，逐个取自 上游 cae9a435：
 * - 主题切换：`lib/theme_cross_fade.dart`（200ms）。
 * - 面板回缩：`lib/popup.dart:71-75`（shrink 200）。
 * - 弹窗：`lib/dialog.dart:35-39`（alert 404）。
 * - 缓动 token：easeOutCubic（`lib/popup.dart:1681-1687`）、easeOut、easeInOut。
 * 数值不自己编，改这里等于改 上游 的时长。
 * 例外：TabFadeMs=300 与两档缓动统一（见 [TabEasing]），是 2026-12-08
 * 用户令“小位移+淡入”改的，不再是上游值，偏离记在各常量注释里。
 *
 * 2026-12-08 清理：长期零生产使用的常量已删（PopupOpenMs、
 * PopupDismissMs、PopupDwellMs、PopupInnerMs、PopupInnerFastMs、
 * DialogSecondaryMs、EntryMs、VisibilityMs、DockMs、
 * EnterStaggerStart），只留仍在用的常量与缓动 token。
 */
object PrismMotion {
    /**
     * 主题切换交叉淡入时长：Flutter 的 `kThemeAnimationDuration`＝200ms，
     * 与 上游 `lib/theme_cross_fade.dart` 的默认 duration 一致。
     */
    const val ThemeFadeMs = 200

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

    /** 按下后回缩。 */
    const val PopupShrinkMs = 200

    /** 弹窗（alert）进出场。 */
    const val DialogMs = 404

    /** 上游 的 easeOutCubic；Compose 的对应曲线。 */
    val EaseOutCubic: Easing = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f)

    /** `Curves.easeIn` = Cubic(0.42, 0.0, 1.0, 1.0)；退场用，与进场 EaseOutCubic 配对（退场先慢后快，不瞬间塌陷）。 */
    val EaseIn: Easing = CubicBezierEasing(0.42f, 0f, 1f, 1f)

    /** `Curves.easeOut` = Cubic(0.0, 0.0, 0.58, 1.0)。2026-12-08 前页签滑动档用的就是它，之后两档统一用 [TabEasing]；本常量保留为上游 token（测试仍断言其曲线）。 */
    val EaseOut: Easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)

    /** `Curves.easeInOut` = Cubic(0.42, 0.0, 0.58, 1.0)。2026-12-08 前页签淡入档用的就是它，之后两档统一用 [TabEasing]；本常量保留为上游 token（测试仍断言其曲线）。 */
    val EaseInOut: Easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

    // ---- 页签切换“小位移+淡入”（2026-12-08 用户令改） ----

    /**
     * 页签切换共用缓动：滑动档与淡入档都用 EaseOutCubic，与底栏胶囊
     * 同一条曲线（300ms easeOutCubic），页和胶囊像一个动作。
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
        tabSlideOffsetX(progress, pageWidthDp, direction, reducedMotion = false)

    /**
     * 同上，减弱动效时位移为 0，只留透明度淡入（better-motion
     * transitions.md reduced-motion fallback：位移／缩放只在无偏好时出现，
     * 透明度淡入人人都有）。
     */
    fun tabSlideOffsetX(
        progress: Float,
        pageWidthDp: Float,
        direction: Int,
        reducedMotion: Boolean,
    ): Float =
        if (reducedMotion) 0f else (1f - progress) * pageWidthDp * TabSlideOffsetFraction * direction

    // ---- 减弱动效门（G-RM） ----
    //
    // Android 没有 iOS 式的“减弱动态效果”开关，唯一系统信号是
    // Settings.Global.ANIMATOR_DURATION_SCALE：开发者选项“删除动画”
    // 会把它置 0，ValueAnimator.areAnimatorsEnabled() 此时返回 false。
    // Compose 动画不自动跟随该值（Compose 用自己的帧时钟，不读
    // animator duration scale），View 侧的 ValueAnimator／ObjectAnimator
    // 则由框架按 scale 缩放时长、scale 0 时直接跳到终态——所以门控必须
    // 手动接，重点在 Compose 侧；View 侧不动（框架已接管）。
    //
    // 减弱时只做透明度过渡（better-motion transitions.md
    // reduced-motion fallback：透明度淡入 150ms ease-out，人人都有；
    // 位移／缩放／模糊只在无偏好时加入；按压缩放可保留）。
    // 门在组合时读一次（各接线点在组合期取 isReducedMotion() 的值）；
    // 设置在界面打开期间才改动时，下次进该界面才生效。

    /**
     * 系统信号换算：动画缩放为 0（开发者选项“删除动画”）即减弱动效。
     * 纯函数，供 JVM 单元测试（测试跑不了 android stub）。
     */
    fun isReducedMotion(animatorsEnabled: Boolean): Boolean = !animatorsEnabled

    /**
     * 生产入口：读系统动画开关。areAnimatorsEnabled() 是 API 26 才有的读法，
     * minSdk 24：26 以下读不到信号，默认全动效（不断言减弱）。
     * JVM 单元测试里 SDK_INT 为 0，走同一条默认分支，不触 android stub。
     */
    fun isReducedMotion(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()
}
