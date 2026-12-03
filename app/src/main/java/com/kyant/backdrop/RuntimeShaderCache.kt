package com.kyant.backdrop

import android.os.Build
import androidx.annotation.RequiresApi

sealed interface RuntimeShaderCache {

    // v3 补注：RuntimeShader 本身是 API 33+，上游快照漏了这层标注；
    // 全部调用点已在 isRuntimeShaderSupported()（@ChecksSdkIntAtLeast
    // TIRAMISU）保护内，见 Lens/RenderEffect/HighlightStyle。
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun obtainRuntimeShader(key: String, string: String): RuntimeShader
}

internal class RuntimeShaderCacheImpl : RuntimeShaderCache {

    private val runtimeShaders = mutableMapOf<String, RuntimeShader>()

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun obtainRuntimeShader(key: String, string: String): RuntimeShader {
        return runtimeShaders.getOrPut(key) { RuntimeShader(string) }
    }

    fun clear() {
        runtimeShaders.clear()
    }
}
