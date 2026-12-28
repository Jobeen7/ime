package com.jobeen.ime.base.speech

/**
 * tinyasr 原生桥（libtinyasr_jni.so，静态链入预编译 libtinyasr.a）。
 * 句柄为原生指针（0＝无效）；每个对象非线程安全，调用方
 * （:speech 进程解码管线）以 audioLock 串行化全部调用。
 * proguard-rules.pro 对本类整类 keep，方法名与 native 符号绑定。
 */
internal object TinyAsrJNI {
    init {
        System.loadLibrary("tinyasr_jni")
    }

    /** 加载模型（未压缩 .tzf＋silero_vad.onnx 路径）；失败返回 0。 */
    external fun loadModel(asrPath: String, vadPath: String): Long

    /** 设置并行线程数（大核数，调用方封顶 4）；须在建会话前调用。 */
    external fun setThreads(model: Long, threads: Int)

    /** 新建识别会话（语言写死 zh-Hans、贪心解码）；失败返回 0。 */
    external fun newSession(model: Long): Long

    /** 推入 16k 单声道 float 音频，返回事件 JSON 数组字符串。 */
    external fun pushAudio(session: Long, pcm: FloatArray): String?

    /** 收尾：返回最后事件 JSON 数组字符串。 */
    external fun finishSession(session: Long): String?

    external fun freeSession(session: Long)

    external fun freeModel(model: Long)
}
