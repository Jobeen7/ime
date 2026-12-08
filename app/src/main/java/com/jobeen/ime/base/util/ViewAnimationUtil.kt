package com.jobeen.ime.base.util

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.view.View
import android.view.animation.DecelerateInterpolator

/**
 * 面板展开起步缩放：大面从 0.98 进场（better-motion），不用 0 的
 * 整面“长出来”。
 */
const val PANEL_EXPAND_START_SCALE = 0.98f

/** 面板展开时长。 */
const val PANEL_EXPAND_DURATION_MS = 120L

/**
 * 面板收起时长：短于展开（better-motion：退出比进入短小）。
 */
const val PANEL_COLLAPSE_DURATION_MS = 100L

/** 进场／收起共用的 ease-out 插值器（进场起步不拖沓）。 */
private val panelEaseOutInterpolator = DecelerateInterpolator()

fun View.slideDownExpand(duration: Long = PANEL_EXPAND_DURATION_MS) {
    animate().cancel()
    animate().setListener(null)
    pivotY = 0f
    scaleY = PANEL_EXPAND_START_SCALE
    visibility = View.VISIBLE
    invalidate()
    animate().scaleY(1f).setDuration(duration).setInterpolator(panelEaseOutInterpolator).start()
}

fun View.slideUpCollapse(
    duration: Long = PANEL_COLLAPSE_DURATION_MS,
    onEnd: (() -> Unit)? = null,
) {
    if (visibility != View.VISIBLE) return
    var cancelled = false
    animate().scaleY(0f).setDuration(duration).setInterpolator(panelEaseOutInterpolator)
        .setListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (cancelled) return
                onEnd?.invoke()
                visibility = View.GONE
                scaleY = 1f
            }

            override fun onAnimationCancel(animation: Animator) {
                cancelled = true
            }
        }).start()
}
