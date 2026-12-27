// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.ai

import android.content.Context
import androidx.core.content.edit
import androidx.room.withTransaction
import com.jobeen.ime.data.database.AppDatabase
import com.jobeen.ime.data.database.JevContact
import com.jobeen.ime.data.database.JevHistory
import com.jobeen.ime.data.database.JevNote
import java.util.UUID

/**
 * 军师记忆仓库（v25）：笔记＋联系人＋可选历史的读写门面。
 * 匹配与上下文拼装是纯函数（[matchMemoryLists]、[buildMemoryContext]），
 * 可单测；DAO 调用只走 suspend，不碰系统服务。
 *
 * 隐私：记忆只存本机私有库，默认不上传；场景回复时命中的背景只
 * 在本次请求里拼进提示词，不存、不记日志；历史默认关，关时一条
 * 对方消息也不记。
 */
class JevMemoryRepository(
    private val db: AppDatabase,
    private val appContext: Context? = null,
) {
    private val notes get() = db.jevNoteDao()
    private val contacts get() = db.jevContactDao()
    private val history get() = db.jevHistoryDao()

    suspend fun getNotesSnapshot(): List<JevNote> = notes.getAll()
    suspend fun getContactsSnapshot(): List<JevContact> = contacts.getAll()
    suspend fun getHistorySnapshot(): List<JevHistory> = history.getAll()

    suspend fun getCounts(): MemoryCounts = MemoryCounts(
        notes = notes.count(),
        contacts = contacts.count(),
        history = history.count(),
    )

    // 匹配快照缓存（.52 审查 P3-4）：场景回复不再每次全表读；
    // 本仓库的写路径使缓存失效（设置页与匹配共用同一单例）。
    @Volatile private var notesCache: List<JevNote>? = null
    @Volatile private var contactsCache: List<JevContact>? = null

    /**
     * 缓存代次：每次失效递增。matchMemory 加载前记代次、回填
     * 前复核——加载期间有写路径失效过，旧快照不得回填成
     * 永久陈旧缓存（失效竞态）。
     */
    private val cacheGeneration = java.util.concurrent.atomic.AtomicLong(0)

    private fun invalidateMatchCache() {
        cacheGeneration.incrementAndGet()
        notesCache = null
        contactsCache = null
    }

    suspend fun insertNote(note: JevNote) { notes.insert(note); invalidateMatchCache() }
    suspend fun updateNote(note: JevNote) { notes.update(note); invalidateMatchCache() }
    suspend fun deleteNote(id: String) { notes.deleteById(id); invalidateMatchCache() }

    suspend fun insertContact(contact: JevContact) { contacts.insert(contact); invalidateMatchCache() }
    suspend fun updateContact(contact: JevContact) { contacts.update(contact); invalidateMatchCache() }
    suspend fun deleteContact(id: String) { contacts.deleteById(id); invalidateMatchCache() }

    suspend fun deleteHistory(id: Long) = history.deleteById(id)

    /** 一键清空：三张表全删（同一事务）。 */
    suspend fun clearAll() {
        db.withTransaction {
            notes.deleteAll()
            contacts.deleteAll()
            history.deleteAll()
        }
        // 事务落定后才失效：事务期间的匹配读到的仍是旧数据，
        // 提前失效会被旧快照回填（代次复核另兜一层）。
        invalidateMatchCache()
    }

    /** 可选历史开关（默认关）：只记在 SharedPreferences，不进库。 */
    fun isHistoryEnabled(): Boolean =
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.getBoolean(KEY_HISTORY_ENABLED, false) ?: false

    fun setHistoryEnabled(enabled: Boolean) {
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit { putBoolean(KEY_HISTORY_ENABLED, enabled) }
    }

    /**
     * 记一条对方消息（仅历史开时调）：speaker 为命中联系人的姓名，
     * 未命中时为“对方”；同一个人同一句已存在时忽略（唯一索引兜底）。
     */
    suspend fun recordHistory(speaker: String, text: String) {
        if (!isHistoryEnabled()) return
        if (speaker.isBlank() || text.isBlank()) return
        history.insertOrIgnore(
            JevHistory(speaker = speaker, text = text, createdAt = System.currentTimeMillis()),
        )
    }

    /**
     * 为一条对方消息匹配记忆：笔记（标签／标题包含）＋联系人
     * （姓名／别名包含）＋命中联系人的近期历史（仅历史开时）。
     * 匹配本身是纯函数，见 [matchMemoryLists]。
     */
    suspend fun matchMemory(message: String): MemoryMatch {
        val generation = cacheGeneration.get()
        val noteList = notesCache ?: notes.getAll().also {
            if (cacheGeneration.get() == generation) notesCache = it
        }
        val contactList = contactsCache ?: contacts.getAll().also {
            if (cacheGeneration.get() == generation) contactsCache = it
        }
        // 先按文本粗筛一次；历史关时直接返回这一遍的结果，不重复过滤。
        val firstPass = matchMemoryLists(message, noteList, contactList, emptyMap())
        if (!isHistoryEnabled()) return firstPass
        // 历史开时只取已命中联系人的近期历史（不全表扫历史），再拼一次。
        val candidateNames = firstPass.contacts.map { it.name }.distinct()
        val historyBySpeaker = candidateNames.associateWith {
            history.getRecentBySpeaker(it, MAX_HISTORY_PER_CONTACT)
        }
        return matchMemoryLists(message, noteList, contactList, historyBySpeaker)
    }

    companion object {
        private const val PREFS_NAME = "jev_memory_prefs"
        private const val KEY_HISTORY_ENABLED = "history_enabled"

        /** 一次请求最多带上的笔记条数（控提示词长度）。 */
        const val MAX_NOTES = 5

        /** 一次请求最多带上的联系人数。 */
        const val MAX_CONTACTS = 3

        /** 每个联系人最多带上的历史条数。 */
        const val MAX_HISTORY_PER_CONTACT = 5

        /** 单条记忆拼进提示词的字符上限（.52 审查：只限条数不限长）。 */
        const val MAX_ITEM_CHARS = 500

        @Volatile
        private var instance: JevMemoryRepository? = null

        fun get(context: Context): JevMemoryRepository =
            instance ?: synchronized(this) {
                instance ?: JevMemoryRepository(
                    AppDatabase.getInstance(context),
                    appContext = context.applicationContext,
                ).also { instance = it }
            }
    }
}

/** 记忆条数（设置页摘要行用）。 */
data class MemoryCounts(
    val notes: Int,
    val contacts: Int,
    val history: Int,
)

/** 一条对方消息命中的记忆：笔记＋联系人＋历史。 */
data class MemoryMatch(
    val notes: List<JevNote>,
    val contacts: List<JevContact>,
    val history: List<JevHistory>,
)

/** 新笔记／联系人的 id 与时间戳（调用方填表时用，纯函数）。 */
fun newMemoryId(): String = UUID.randomUUID().toString()

/**
 * 记忆匹配（纯函数，可单测）：消息正文含笔记的任一标签或标题即
 * 命中该笔记；含联系人的姓名或任一别名即命中该联系人；历史只取
 * 已命中联系人的（按人名给，不按消息再筛）。
 * 比较先做空白归一化与英文小写（中文不受影响）；空标签／空标题／
 * 空姓名不参与匹配；命中后按 DAO 的顺序（updatedAt 倒序）截断到上限。
 */
fun matchMemoryLists(
    message: String,
    notes: List<JevNote>,
    contacts: List<JevContact>,
    historyBySpeaker: Map<String, List<JevHistory>>,
): MemoryMatch {
    val haystack = message.lowercase()
    val matchedNotes = notes.filter { note ->
        val tags = note.tags.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }
        // 空标签／空标题不进 keys：空串是任何串的子串，不滤掉会让每条笔记都命中。
        val keys = (tags + note.title.trim()).filter { it.isNotEmpty() }
        keys.any { it.lowercase() in haystack }
    }.take(JevMemoryRepository.MAX_NOTES)
    val matchedContacts = contacts.filter { contact ->
        val keys = listOf(contact.name.trim()) +
            contact.aliases.split('\n').map { it.trim() }
        keys.filter { it.isNotEmpty() }.any { it.lowercase() in haystack }
    }.take(JevMemoryRepository.MAX_CONTACTS)
    val matchedHistory = matchedContacts.flatMap { contact ->
        historyBySpeaker[contact.name].orEmpty()
    }
    // 历史按时间倒序取、拼进提示词时按时间正序（先说的在前）。
    val orderedHistory = matchedHistory.sortedBy { it.createdAt }.takeLast(
        JevMemoryRepository.MAX_HISTORY_PER_CONTACT * matchedContacts.size.coerceAtLeast(1),
    )
    return MemoryMatch(notes = matchedNotes, contacts = matchedContacts, history = orderedHistory)
}

/**
 * 记忆上下文（纯函数，可单测）：把命中的联系人＋笔记＋历史拼成
 * 提示词里的“已知背景”块。无命中时返回空串（模板里不留空头）。
 * 每行只写事实本身；末尾禁编造一句由系统提示词定，这里只给事实。
 */
fun buildMemoryContext(match: MemoryMatch): String {
    if (match.notes.isEmpty() && match.contacts.isEmpty() && match.history.isEmpty()) return ""
    val lines = buildList {
        add("已知背景（只用下面这些事实，不要编造背景里没有的事实）：")
        for (contact in match.contacts) {
            val relation = contact.relationship.trim().takeIf { it.isNotEmpty() }
                ?.let { "（$it）" }.orEmpty()
            val note = contact.note.trim().takeIf { it.isNotEmpty() }
                ?.let { "，备注：${truncateMemoryText(it)}" }.orEmpty()
            add("联系人：${truncateMemoryText(contact.name, 100)}$relation$note")
        }
        for (note in match.notes) {
            val title = note.title.trim().takeIf { it.isNotEmpty() } ?: "未命名"
            add("笔记「${truncateMemoryText(title, 100)}」：${truncateMemoryText(note.content.trim())}")
        }
        for (record in match.history) {
            add("${truncateMemoryText(record.speaker, 100)}以前说过：${truncateMemoryText(record.text.trim())}")
        }
    }
    return lines.joinToString("\n") + "\n\n"
}

/** 单条记忆截断（纯函数）：超限截断加省略号，防长笔记撑爆提示词。 */
fun truncateMemoryText(text: String, limit: Int = JevMemoryRepository.MAX_ITEM_CHARS): String =
    if (text.length <= limit) text else text.take(limit) + "…"

/**
 * 确认框记忆预览（纯函数，.52 审查）：列出将随请求发送的命中项
 * （联系人称呼、笔记标题、历史发言人＋首段），用户确认前看得到
 * 实际发送范围，不再只报条数。
 */
fun memoryPreviewLines(match: MemoryMatch): List<String> = buildList {
    for (contact in match.contacts) {
        add("联系人：${truncateMemoryText(contact.name.trim(), 50)}")
    }
    for (note in match.notes) {
        val title = note.title.trim().ifEmpty { "未命名" }
        add("笔记「${truncateMemoryText(title, 50)}」：${truncateMemoryText(note.content.trim().replace('\n', ' '), 60)}")
    }
    for (record in match.history) {
        add("历史（${truncateMemoryText(record.speaker.trim(), 50)}）：${truncateMemoryText(record.text.trim().replace('\n', ' '), 60)}")
    }
}
