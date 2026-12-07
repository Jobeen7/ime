// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.ai

import com.jobeen.ime.data.database.JevContact
import com.jobeen.ime.data.database.JevHistory
import com.jobeen.ime.data.database.JevNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 军师记忆匹配与上下文拼装单测（纯函数，不碰 Room）：
 * 笔记按标签／标题包含匹配，联系人按姓名／别名包含匹配，
 * 历史只取已命中联系人的，上下文无命中时为空串。
 */
class JevMemoryTest {

    private fun note(id: String, title: String, tags: String, content: String) =
        JevNote(id = id, title = title, tags = tags, content = content, createdAt = 1, updatedAt = 1)

    private fun contact(id: String, name: String, aliases: String, relationship: String, note: String) =
        JevContact(
            id = id, name = name, aliases = aliases,
            relationship = relationship, note = note, createdAt = 1, updatedAt = 1,
        )

    private fun history(speaker: String, text: String, createdAt: Long) =
        JevHistory(speaker = speaker, text = text, createdAt = createdAt)

    @Test
    fun noteMatchedByTag() {
        val match = matchMemoryLists(
            message = "这个月房租什么时候交？",
            notes = listOf(note("1", "房租", "房租，钱", "房租 5000，月底交")),
            contacts = emptyList(),
            historyBySpeaker = emptyMap(),
        )
        assertEquals(listOf("1"), match.notes.map { it.id })
    }

    @Test
    fun noteMatchedByTitle() {
        val match = matchMemoryLists(
            message = "下雨了，记得带伞",
            notes = listOf(note("1", "下雨", "", "下雨天她心情不好")),
            contacts = emptyList(),
            historyBySpeaker = emptyMap(),
        )
        assertEquals(listOf("1"), match.notes.map { it.id })
    }

    @Test
    fun noteNotMatchedWithoutTagOrTitle() {
        // 内容里有词不算：只按标签／标题匹配，不按正文匹配。
        val match = matchMemoryLists(
            message = "房租",
            notes = listOf(note("1", "生活", "水电", "房租 5000")),
            contacts = emptyList(),
            historyBySpeaker = emptyMap(),
        )
        assertTrue(match.notes.isEmpty())
    }

    @Test
    fun emptyTagAndTitleNeverMatch() {
        val match = matchMemoryLists(
            message = "随便聊聊",
            notes = listOf(note("1", "", "", "内容")),
            contacts = emptyList(),
            historyBySpeaker = emptyMap(),
        )
        assertTrue(match.notes.isEmpty())
    }

    @Test
    fun contactMatchedByNameAndAlias() {
        val match = matchMemoryLists(
            message = "小美说她明天出差",
            notes = emptyList(),
            contacts = listOf(
                contact("1", "小美", "美美\nmary", "对象", "喜欢吃辣"),
                contact("2", "张总", "", "客户", ""),
            ),
            historyBySpeaker = emptyMap(),
        )
        assertEquals(listOf("1"), match.contacts.map { it.id })
        val aliasMatch = matchMemoryLists(
            message = "美美，你在吗",
            notes = emptyList(),
            contacts = listOf(contact("1", "小美", "美美\nmary", "对象", "")),
            historyBySpeaker = emptyMap(),
        )
        assertEquals(listOf("1"), aliasMatch.contacts.map { it.id })
    }

    @Test
    fun asciiMatchIsCaseInsensitive() {
        val match = matchMemoryLists(
            message = "Hi MARY, are you there?",
            notes = emptyList(),
            contacts = listOf(contact("1", "小美", "mary", "对象", "")),
            historyBySpeaker = emptyMap(),
        )
        assertEquals(listOf("1"), match.contacts.map { it.id })
    }

    @Test
    fun historyOnlyForMatchedContactsInChronologicalOrder() {
        val match = matchMemoryLists(
            message = "小美，明天见",
            notes = emptyList(),
            contacts = listOf(contact("1", "小美", "", "对象", "")),
            historyBySpeaker = mapOf(
                "小美" to listOf(
                    history("小美", "后说的", 30),
                    history("小美", "先说的", 10),
                    history("小美", "中间说的", 20),
                ),
                // 未命中联系人的历史不带上。
                "张总" to listOf(history("张总", "别带上", 40)),
            ),
        )
        assertEquals(listOf("先说的", "中间说的", "后说的"), match.history.map { it.text })
    }

    @Test
    fun capsApplied() {
        val notes = (1..8).map { note("$it", "房租", "房租", "内容$it") }
        val contacts = (1..5).map { contact("$it", "小美", "", "", "") }
        val match = matchMemoryLists(
            message = "小美，房租",
            notes = notes,
            contacts = contacts,
            historyBySpeaker = emptyMap(),
        )
        assertEquals(JevMemoryRepository.MAX_NOTES, match.notes.size)
        assertEquals(JevMemoryRepository.MAX_CONTACTS, match.contacts.size)
    }

    @Test
    fun emptyMatchBuildsEmptyContext() {
        assertEquals("", buildMemoryContext(MemoryMatch(emptyList(), emptyList(), emptyList())))
    }

    @Test
    fun contextContainsContactNoteAndHistory() {
        val context = buildMemoryContext(
            MemoryMatch(
                notes = listOf(note("1", "房租", "房租", "房租 5000，月底交")),
                contacts = listOf(contact("1", "小美", "", "对象", "喜欢吃辣")),
                history = listOf(history("小美", "明天要出差", 10)),
            ),
        )
        assertTrue(context.contains("联系人：小美（对象），备注：喜欢吃辣"))
        assertTrue(context.contains("笔记「房租」：房租 5000，月底交"))
        assertTrue(context.contains("小美以前说过：明天要出差"))
        assertTrue(context.contains("不要编造背景里没有的事实"))
    }

    @Test
    fun contextOmitsBlankRelationshipAndNote() {
        val context = buildMemoryContext(
            MemoryMatch(
                notes = emptyList(),
                contacts = listOf(contact("1", "张总", "", "", "")),
                history = emptyList(),
            ),
        )
        assertTrue(context.contains("联系人：张总"))
        // 头行“已知背景（只用下面这些事实……”本身含括号，只断言联系人行后无关系括号。
        assertTrue(!context.contains("张总（"))
        assertTrue(!context.contains("备注"))
    }
}
