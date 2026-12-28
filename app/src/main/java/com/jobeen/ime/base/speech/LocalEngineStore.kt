package com.jobeen.ime.base.speech

import android.content.Context
import androidx.core.content.edit

/** 本地语音引擎：默认 X-ASR，tinyasr 为可选引擎（按需下载模型）。 */
enum class LocalEngine(val id: String) {
    X_ASR("x-asr"),
    TINYASR("tinyasr"),
    ;

    companion object {
        fun fromId(id: String?): LocalEngine =
            entries.firstOrNull { it.id == id } ?: X_ASR
    }
}

/**
 * 本地引擎选择偏好：与语音客户端共用 speech_client prefs，
 * 客户端与设置页共用这一份读写，不各写一份键名。
 */
object LocalEngineStore {
    private const val PREFS_NAME = "speech_client"
    private const val KEY_LOCAL_ENGINE = "local_engine"

    fun selected(context: Context): LocalEngine =
        LocalEngine.fromId(
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_LOCAL_ENGINE, null),
        )

    fun setSelected(context: Context, engine: LocalEngine) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_LOCAL_ENGINE, engine.id)
        }
    }

    /**
     * 实际生效引擎（纯函数）：所选引擎模型就绪用所选；选 tinyasr
     * 但其模型未就绪时回落 X-ASR（若就绪）；其余情况无可用引擎。
     */
    internal fun resolveEffective(
        selected: LocalEngine,
        xAsrReady: Boolean,
        tinyAsrReady: Boolean,
    ): LocalEngine? = when (selected) {
        LocalEngine.X_ASR -> if (xAsrReady) LocalEngine.X_ASR else null
        LocalEngine.TINYASR -> when {
            tinyAsrReady -> LocalEngine.TINYASR
            xAsrReady -> LocalEngine.X_ASR
            else -> null
        }
    }
}
