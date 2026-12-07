// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * 军师记忆（命令面板“场景回复”的本地记忆，v25）：
 * 设计思路参考上游完整版场景助手的 knowledge base（见
 * THIRD_PARTY_NOTICES 登记；未复制其代码，实体与 DAO 均为 Jime 自写）。
 *
 * 两张主表＋一张可选历史表，全部存在应用私有库（AppDatabase），
 * 默认不上传、不进备份以外的任何地方：
 * - [JevNote]：用户写的笔记，打标签；场景回复时按标签／标题包含
 *   匹配（不用语义检索、不用向量库）；
 * - [JevContact]：联系人档案（姓名／别名／关系／备注）；场景回复
 *   时按姓名／别名包含匹配（消息正文提到名字才命中）；
 * - [JevHistory]：可选历史（默认关）：对方发来的消息，按“谁说的＋
 *   原文”去重（speaker＋text 唯一索引，重复写直接忽略）。
 *
 * 写笔记／联系人／历史时不调 LLM（本地插表而已）；读到的记忆只
 * 在本次场景回复请求里拼进提示词当上下文，不存、不记日志。
 */
@Entity(tableName = "jev_notes")
data class JevNote(
    @PrimaryKey
    val id: String,
    /** 标题（匹配键之一：消息正文含标题即命中）。 */
    val title: String,
    /** 标签，逗号分隔（匹配键之一：消息正文含任一标签即命中）。 */
    val tags: String,
    /** 笔记正文（命中后拼进提示词的事实）。 */
    val content: String,
    val createdAt: Long,
    val updatedAt: Long,
)

/** 联系人档案（军师记忆）。 */
@Entity(tableName = "jev_contacts")
data class JevContact(
    @PrimaryKey
    val id: String,
    /** 姓名（匹配键：消息正文含姓名或任一别名即命中）。 */
    val name: String,
    /** 别名，每行一个。 */
    val aliases: String,
    /** 关系（如：对象、客户、朋友；可空）。 */
    val relationship: String,
    /** 备注（命中后拼进提示词的事实）。 */
    val note: String,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * 可选历史（默认关）：场景回复运行时记下的对方消息。
 * speaker＋text 唯一索引——同一个人重复说同一句只记一次。
 */
@Entity(
    tableName = "jev_history",
    indices = [Index(value = ["speaker", "text"], unique = true)],
)
data class JevHistory(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    /** 谁说的：命中联系人的姓名，未命中时为“对方”。 */
    val speaker: String,
    /** 对方消息原文。 */
    val text: String,
    val createdAt: Long,
)

/** 笔记 DAO。 */
@Dao
interface JevNoteDao {
    @Query("SELECT * FROM jev_notes ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<JevNote>>

    @Query("SELECT * FROM jev_notes ORDER BY updatedAt DESC")
    suspend fun getAll(): List<JevNote>

    @Query("SELECT * FROM jev_notes WHERE id = :id")
    suspend fun getById(id: String): JevNote?

    @Insert
    suspend fun insert(note: JevNote)

    @Update
    suspend fun update(note: JevNote): Int

    @Query("DELETE FROM jev_notes WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query("DELETE FROM jev_notes")
    suspend fun deleteAll(): Int

    @Query("SELECT COUNT(*) FROM jev_notes")
    suspend fun count(): Int
}

/** 联系人 DAO。 */
@Dao
interface JevContactDao {
    @Query("SELECT * FROM jev_contacts ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<JevContact>>

    @Query("SELECT * FROM jev_contacts ORDER BY updatedAt DESC")
    suspend fun getAll(): List<JevContact>

    @Query("SELECT * FROM jev_contacts WHERE id = :id")
    suspend fun getById(id: String): JevContact?

    @Insert
    suspend fun insert(contact: JevContact)

    @Update
    suspend fun update(contact: JevContact): Int

    @Query("DELETE FROM jev_contacts WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query("DELETE FROM jev_contacts")
    suspend fun deleteAll(): Int

    @Query("SELECT COUNT(*) FROM jev_contacts")
    suspend fun count(): Int
}

/** 可选历史 DAO。 */
@Dao
interface JevHistoryDao {
    @Query("SELECT * FROM jev_history ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<JevHistory>>

    @Query("SELECT * FROM jev_history ORDER BY createdAt DESC")
    suspend fun getAll(): List<JevHistory>

    @Query("SELECT * FROM jev_history WHERE speaker = :speaker ORDER BY createdAt DESC LIMIT :limit")
    suspend fun getRecentBySpeaker(speaker: String, limit: Int): List<JevHistory>

    /** 去重写入：同一个人同一句已存在时忽略（唯一索引兜底）。 */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOrIgnore(record: JevHistory): Long

    @Query("DELETE FROM jev_history WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM jev_history")
    suspend fun deleteAll(): Int

    @Query("SELECT COUNT(*) FROM jev_history")
    suspend fun count(): Int
}
