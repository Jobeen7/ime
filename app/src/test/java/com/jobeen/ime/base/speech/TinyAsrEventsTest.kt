package com.jobeen.ime.base.speech

import org.junit.Assert.assertEquals
import org.junit.Test

class TinyAsrEventsTest {
    @Test
    fun commitAppendsAndPartialReplaces() {
        val transcript = TinyAsrTranscript()
        assertEquals(
            "你好世",
            transcript.apply(
                """[{"type":"partial","open":[{"text":"你好"}],"tail":[{"text":"世"}]}]""",
            ),
        )
        // partial 整段替换上一 partial，不是追加
        assertEquals(
            "你好世界",
            transcript.apply(
                """[{"type":"partial","open":[{"text":"你好世界"}],"tail":[]}]""",
            ),
        )
        assertEquals(
            "你好世界。",
            transcript.apply("""[{"type":"commit","words":[{"text":"你好世界。"}]}]"""),
        )
        // commit 后新的 partial 追加在定稿之后
        assertEquals(
            "你好世界。今天天气",
            transcript.apply(
                """[{"type":"partial","open":[{"text":"今天"}],"tail":[{"text":"天气"}]}]""",
            ),
        )
        assertEquals(
            "你好世界。今天天气不错。",
            transcript.apply(
                """[{"type":"commit","words":[{"text":"今天天气不错。"}]}]""",
            ),
        )
        assertEquals("你好世界。今天天气不错。", transcript.finalText())
    }

    @Test
    fun eouIgnoredAndEnglishWordsSpaced() {
        val transcript = TinyAsrTranscript()
        assertEquals(
            "Hello world",
            transcript.apply(
                """[{"type":"commit","words":[{"text":"Hello"},{"text":"world"}]},""" +
                    """{"type":"eou","at":1.2,"p":0.93}]""",
            ),
        )
    }

    @Test
    fun replaceSwapsCommitted() {
        val transcript = TinyAsrTranscript()
        transcript.apply("""[{"type":"commit","words":[{"text":"旧文本"}]}]""")
        assertEquals(
            "新文本",
            transcript.apply("""[{"type":"replace","words":[{"text":"新文本"}]}]"""),
        )
    }

    @Test
    fun malformedJsonDoesNotCrashOrChangeText() {
        val transcript = TinyAsrTranscript()
        transcript.apply("""[{"type":"commit","words":[{"text":"你好"}]}]""")
        assertEquals("你好", transcript.apply("not json"))
        assertEquals("你好", transcript.apply("""[{"type":"commit","words":[{"text":"未闭合}]"""))
        assertEquals("你好", transcript.apply(null))
        assertEquals("你好", transcript.apply(""))
        assertEquals("你好", transcript.apply("[]"))
    }

    @Test
    fun escapedTextDecoded() {
        val transcript = TinyAsrTranscript()
        assertEquals(
            "他说\"好\"\n",
            transcript.apply(
                """[{"type":"commit","words":[{"text":"他说\"好\"\n"}]}]""",
            ),
        )
        assertEquals(
            "他说\"好\"\n你",
            transcript.apply(
                """[{"type":"partial","open":[{"text":"你"}],"tail":[]}]""",
            ),
        )
    }
}

class LocalEngineResolveTest {
    @Test
    fun selectedReadyUsesSelected() {
        assertEquals(
            LocalEngine.X_ASR,
            LocalEngineStore.resolveEffective(LocalEngine.X_ASR, true, true),
        )
        assertEquals(
            LocalEngine.TINYASR,
            LocalEngineStore.resolveEffective(LocalEngine.TINYASR, true, true),
        )
    }

    @Test
    fun tinyNotReadyFallsBackToXAsr() {
        assertEquals(
            LocalEngine.X_ASR,
            LocalEngineStore.resolveEffective(LocalEngine.TINYASR, true, false),
        )
    }

    @Test
    fun noneReadyIsNull() {
        assertEquals(
            null,
            LocalEngineStore.resolveEffective(LocalEngine.TINYASR, false, false),
        )
        assertEquals(
            null,
            LocalEngineStore.resolveEffective(LocalEngine.X_ASR, false, true),
        )
    }

    @Test
    fun unknownIdDefaultsToXAsr() {
        assertEquals(LocalEngine.X_ASR, LocalEngine.fromId(null))
        assertEquals(LocalEngine.X_ASR, LocalEngine.fromId("bogus"))
        assertEquals(LocalEngine.TINYASR, LocalEngine.fromId("tinyasr"))
    }
}
