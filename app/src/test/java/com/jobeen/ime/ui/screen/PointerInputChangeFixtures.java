package com.jobeen.ime.ui.screen;

import androidx.compose.ui.input.pointer.PointerInputChange;
import androidx.compose.ui.input.pointer.PointerInputTestUtilKt;
import java.util.Collections;

/**
 * 构造 tap 的 down/up change。
 * compose 的 down()/up() 测试工具在 ui 模块是 internal，Kotlin 测调用不了；
 * javac 不认 Kotlin internal，这里用 Java 直接调（JVM 层它们是 public static）。
 */
public final class PointerInputChangeFixtures {
    private PointerInputChangeFixtures() {}

    public static PointerInputChange tapDown(float x, float y) {
        return PointerInputTestUtilKt.down(0L, 0L, x, y, Collections.emptyList());
    }

    public static PointerInputChange tapUp(PointerInputChange down) {
        return PointerInputTestUtilKt.up(down, 100L);
    }
}
