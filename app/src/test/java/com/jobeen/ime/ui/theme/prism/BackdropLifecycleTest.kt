// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P2-6b：backdrop 图层只在 Activity 可见时存在。
 * 本文件钉死门控规则（[backdropActiveFor]）——
 * 只有生命周期 ≥ STARTED 才建背板：
 * - onStop 落到 CREATED → 不建，图层释放；
 * - 暂停但可见（多窗口、透明 Activity 在上）停在 STARTED → 仍建，玻璃不丢；
 * - RESUMED 当然建。
 *
 * 覆盖缺口（需 Compose UI 测试，JVM 测不了）：
 * - rememberLifecycleGatedLayerBackdrop 在 onStop 时真把
 *   rememberLayerBackdrop 逐出组合、GraphicsContextObserver.onForgotten
 *   真调 releaseGraphicsLayer——这是 Compose 运行时的行为，
 *   机制已由字节码核实（见 KyantGlass.kt 注释），无 Robolectric
 *   的本机上无法用单测驱动。
 * - 恢复时背板重建、玻璃无闪烁——需真机验收。
 */
class BackdropLifecycleTest {

    @Test
    fun backdropActiveFor_created_isFalse_releasesOnStop() {
        // onStop 把生命周期落到 CREATED——这就是释放发生的点。
        assertFalse(backdropActiveFor(Lifecycle.State.CREATED))
    }

    @Test
    fun backdropActiveFor_initialized_isFalse() {
        assertFalse(backdropActiveFor(Lifecycle.State.INITIALIZED))
    }

    @Test
    fun backdropActiveFor_destroyed_isFalse() {
        assertFalse(backdropActiveFor(Lifecycle.State.DESTROYED))
    }

    @Test
    fun backdropActiveFor_started_isTrue_keepsGlassWhenPausedButVisible() {
        // 暂停但可见（多窗口、透明 Activity 在上）停在 STARTED，
        // 玻璃必须留着——门控用 STARTED 不用 RESUMED 就是为这一条。
        assertTrue(backdropActiveFor(Lifecycle.State.STARTED))
    }

    @Test
    fun backdropActiveFor_resumed_isTrue() {
        assertTrue(backdropActiveFor(Lifecycle.State.RESUMED))
    }

    @Test
    fun backdropActiveFor_glassOff_neverBuilds() {
        // 玻璃档位＝无：无人采样背板，可见也不建（省全屏录制）。
        assertFalse(backdropActiveFor(Lifecycle.State.RESUMED, glassEnabled = false))
        assertFalse(backdropActiveFor(Lifecycle.State.STARTED, glassEnabled = false))
        assertTrue(backdropActiveFor(Lifecycle.State.RESUMED, glassEnabled = true))
        assertFalse(backdropActiveFor(Lifecycle.State.CREATED, glassEnabled = true))
    }
}
