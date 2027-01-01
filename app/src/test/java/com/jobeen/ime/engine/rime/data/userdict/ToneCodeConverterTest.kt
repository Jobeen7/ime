package com.jobeen.ime.engine.rime.data.userdict

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 无调→带调转换守卫（2027-01-01 恒健达查不到根因）。 */
class ToneCodeConverterTest {

    private val table = ToneCodeConverter.parseCharTable(
        """
        # Rime dictionary
        ---
        name: zi
        ...
        恒	héng	100
        健	jiàn	100
        达	dá	100
        陈	chén	100
        行	háng	50
        行	xíng	100
        绿	lǜ	100
        """.trimIndent(),
    )

    @Test
    fun untonedConvertsByCharTable() {
        assertEquals("héng jiàn dá", table.convert("恒健达", "heng jian da"))
        assertEquals("chén", table.convert("陈", "chen"))
        // ü 按 v 对应
        assertEquals("lǜ", table.convert("绿", "lv"))
    }

    @Test
    fun tonedCodeKeptAsIs() {
        assertEquals("héng jiàn dá", table.convert("恒健达", "héng jiàn dá"))
    }

    @Test
    fun polyphoneDisambiguatedByUntonedSyllable() {
        assertEquals("háng", table.convert("行", "hang"))
        assertEquals("xíng", table.convert("行", "xing"))
    }

    @Test
    fun unconvertibleReturnsNull() {
        // 字数与音节数不等（自定义码/缩写）不猜
        assertNull(table.convert("恒健达", "hjd"))
        // 字表没有的字不猜
        assertNull(table.convert("恒健龘", "heng jian da"))
        // 非拼音码不猜
        assertNull(table.convert("恒健达", "heng jian da2"))
    }

    @Test
    fun convertFileInPlaceOnlyConvertsConvertibleRows() {
        val dir = Files.createTempDirectory("tone-convert").toFile()
        try {
            val file = File(dir, "batch.txt")
            file.writeText(
                "恒健达\theng jian da\t1\n陈\tchén\t5\n恒健达\thjd\t2\n",
                Charsets.UTF_8,
            )
            assertEquals(1, ToneCodeConverter.convertFileInPlace(file, table))
            assertEquals(
                "恒健达\théng jiàn dá\t1\n陈\tchén\t5\n恒健达\thjd\t2\n",
                file.readText(Charsets.UTF_8),
            )
        } finally {
            dir.deleteRecursively()
        }
    }
}
