// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * 设置页主题模式的「进程内可变状态」（2026-12-06）。
 *
 * 旧实现切换主题靠 `Activity.recreate()`：整棵 Compose 树被重建，
 * 交叉淡入根本来不及播，观感就是硬切一下。这里把模式放进 Compose
 * 状态，切主题时只触发重组，`ImeTheme` 里的 `PrismThemeCrossFade`
 * 才能按 上游 `theme_cross_fade.dart` 的 200ms 淡出旧帧。
 *
 * 偏好仍落盘在 `AppAppearance` 的 SharedPreferences 里，这里只做
 * 「同进程立刻生效 + 通知重组」。
 */
object AppAppearanceState {

    private var revision by mutableIntStateOf(0)

    /** 读一次版本号即订阅：任何主题切换都会让调用方重组。 */
    fun observe(): Int = revision

    /** 当前模式（读 prefs 并订阅变更）。 */
    fun mode(context: Context): AppAppearanceMode {
        observe()
        return AppAppearance.getMode(context)
    }

    /** 是否动态取色（同样订阅变更）。 */
    fun useDynamicColor(context: Context): Boolean {
        observe()
        return AppAppearance.useDynamicColor(context)
    }

    /** 写盘并通知：不重建 Activity，交给交叉淡入。 */
    fun setMode(context: Context, mode: AppAppearanceMode) {
        AppAppearance.setMode(context, mode)
        revision++
    }
}
