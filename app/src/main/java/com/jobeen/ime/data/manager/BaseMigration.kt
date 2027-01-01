// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.manager

import android.content.Context
import com.jobeen.ime.base.util.DigestUtil
import java.io.File
import timber.log.Timber

/**
 * 内置方案 Lite → Base 的用户词迁移（2026-12-31 用户定：四端统一，
 * 用户词完整保留是最高优先级）。
 *
 * 口径：
 * - 只迁「靠共享层内置方案」的目录：目录自带 wanxiang_lite 方案文件
 *   （用户自己导入的 Lite 集）或已自带 wanxiang 方案文件时整目录不动，
 *   它的用户词库归它自己的方案管。
 * - 迁法是复制不搬移：wanxiang_lite.userdb（LevelDB 目录）逐文件复制
 *   为 wanxiang.userdb，复制后逐文件比大小 + SHA-256，全部一致才算
 *   成功；原 wanxiang_lite.userdb 原样保留在原地作回滚备份，永不删除。
 *   快照文本 wanxiang_lite.userdb.txt 同口径复制为 wanxiang.userdb.txt
 *   （目标已存在时不覆盖）。wanxiang_lite.custom.yaml 复制为
 *   wanxiang.custom.yaml（目标已存在时不覆盖，原文件保留）。
 * - 目标 wanxiang.userdb 已存在（两本都有词）时不覆盖、不删除任何
 *   一本：写待合并标记，引擎就绪后由 WebDavSync.ensureBaseMerge 把
 *   Lite 词条合并进 Base 并逐条核对条数与权重，核对通过才清标记；
 *   Lite 原库仍保留。
 * - 启用表改写：default.custom.yaml 与启用偏好里的 wanxiang_lite
 *   换成 wanxiang（去重保序），否则启用表指向已不存在的内置方案。
 * - 幂等：每启动跑一遍，已迁目录（wanxiang.userdb 存在且无待合并
 *   标记）只做启用表核对；复制中途崩溃留下的半成品目标目录靠
 *   「复制到临时目录、校验、再 rename」避免被当成完整词库。
 * - 补合并一次：迁移后曾有版本默认选中回滚旧库，造词只进
 *   wanxiang_lite 且不同步。双库并存且未补合并过的目录（无论有无
 *   已迁移标记）重新留待合并标记，同步时全量合并核对；核对通过
 *   写补合并完成标记，后续启动不再重复。旧库始终保留不删。
 * - 声调修复一次（2027-01-01）：Lite 无调键复制进 Base 后查不到
 *   （Base 查询用带调音节拼键）。未做过声调修复的目录留待合并
 *   标记，同步时把 Lite 原库与 Base 里的无调键按字表转带调键
 *   重新导入并核对权重，核对通过后清理无调死键、写完成标记。
 */
object BaseMigration {

    const val LITE_DICT = "wanxiang_lite"
    const val BASE_DICT = "wanxiang"

    /** 待合并标记文件名（目录内隐藏文件，引擎与同步均不认它）。 */
    const val PENDING_MERGE_MARKER = ".base-merge-pending"

    /** 已迁移标记：复制或合并核对完成后写入，后续启动不再重复处理。 */
    const val MIGRATED_MARKER = ".base-migrated"

    /** 补合并完成标记：旧库全量合并核对通过后写入，只补一次。 */
    const val REPAIR_MERGED_MARKER = ".base-merge-repair-done"

    /** 声调修复完成标记：无调键转带调核对通过后写入，只修一次。 */
    const val TONE_REPAIR_MARKER = ".base-tone-repair-done"

    enum class DirResult {
        /** 自带方案文件或无 Lite 用户词，无事可做。 */
        SKIPPED,

        /** Lite 用户词已复制为 Base 并校验一致。 */
        COPIED,

        /** 两本都有词，已留待合并标记，等引擎合并核对。 */
        PENDING_MERGE,

        /** 复制或校验失败：原库未动，下次启动重试。 */
        FAILED,
    }

    /**
     * 迁移全部方案目录 + 启用偏好。必须在引擎启动前调用（LevelDB
     * 未被打开时复制才是一致快照）。失败只记日志不抛错：原库保留，
     * 下次启动重试；启用表改写与词库复制相互独立，任一失败不连带
     * 回滚另一项（启用表指向 Base 而词库未迁时，下次启动补迁）。
     */
    fun run(root: File, context: Context) {
        runCatching {
            val dirs = SchemeDirs.listDirs(root).ifEmpty {
                listOf(File(root, SchemeDirs.INITIAL_DIR))
            }
            for (dir in dirs) {
                val result = migrateDir(dir)
                if (result != DirResult.SKIPPED) {
                    Timber.i("base migration dir=%s result=%s", dir.name, result)
                }
            }
            rewriteEnabledPrefs(context)
        }.onFailure { Timber.w(it, "base migration failed") }
    }

    /** 单目录迁移（纯文件逻辑，供单测）。 */
    internal fun migrateDir(dir: File): DirResult {
        if (!dir.isDirectory) return DirResult.SKIPPED
        // 自带方案文件的目录是用户自己的方案集，不动它的用户词库。
        if (File(dir, "$LITE_DICT.schema.yaml").isFile) return DirResult.SKIPPED
        if (File(dir, "$BASE_DICT.schema.yaml").isFile) return DirResult.SKIPPED

        val liteDb = File(dir, "$LITE_DICT.userdb")
        val baseDb = File(dir, "$BASE_DICT.userdb")
        val hasLite = liteDb.exists()
        val hasBase = baseDb.exists()

        rewriteDefaultCustom(dir)
        copyIfAbsent(
            File(dir, "$LITE_DICT.custom.yaml"),
            File(dir, "$BASE_DICT.custom.yaml"),
        )

        if (!hasLite && !hasBase) return DirResult.SKIPPED
        if (hasBase) {
            // 已有 Base 库：谁也不覆盖，留标记等引擎合并核对。已迁移
            // 标记不挡补合并（迁移后造进旧库的词也要并入）与声调
            // 修复（无调死键转带调）；两者核对通过后有完成标记，
            // 后续启动跳过。待合并标记已在时保持原样（幂等，合并
            // 失败下轮同步重试）。只有 Base 一本也要修声调（同步
            // 下载曾剥声调，死键在 Base 库里）。
            if (File(dir, REPAIR_MERGED_MARKER).isFile &&
                File(dir, TONE_REPAIR_MARKER).isFile &&
                !hasPendingMerge(dir)
            ) {
                return DirResult.SKIPPED
            }
            val marker = File(dir, PENDING_MERGE_MARKER)
            if (!marker.exists()) {
                runCatching { marker.writeText("lite=$LITE_DICT base=$BASE_DICT\n") }
            }
            return DirResult.PENDING_MERGE
        }
        if (File(dir, MIGRATED_MARKER).isFile) return DirResult.SKIPPED
        return if (copyVerified(liteDb, baseDb)) {
            runCatching { File(dir, MIGRATED_MARKER).writeText("copied\n") }
            // 复制的是无调键，Base 下查不到：留待合并标记，同步时
            // 转带调键重新导入核对（补合并与声调修复同轮做）。
            runCatching {
                File(dir, PENDING_MERGE_MARKER)
                    .writeText("lite=$LITE_DICT base=$BASE_DICT\n")
            }
            copyIfAbsent(
                File(dir, "$LITE_DICT.userdb.txt"),
                File(dir, "$BASE_DICT.userdb.txt"),
            )
            DirResult.COPIED
        } else {
            DirResult.FAILED
        }
    }

    /** 目录是否留有待合并标记。 */
    fun hasPendingMerge(dir: File): Boolean = File(dir, PENDING_MERGE_MARKER).isFile

    /** 合并核对通过后清待合并标记并写已迁移＋补合并＋声调修复完成标记。 */
    fun clearPendingMerge(dir: File) {
        runCatching { File(dir, PENDING_MERGE_MARKER).delete() }
        runCatching { File(dir, MIGRATED_MARKER).writeText("merged\n") }
        runCatching { File(dir, REPAIR_MERGED_MARKER).writeText("merged\n") }
        runCatching { File(dir, TONE_REPAIR_MARKER).writeText("merged\n") }
    }

    /**
     * 复制文件或目录树到 [dest] 并逐文件校验（大小 + SHA-256）。
     * 先复制到同目录临时名、校验通过再 rename 到目标名：中途崩溃
     * 只留临时目录，不留半成品目标。目标已存在时直接返回 false
     * （绝不覆盖）。源在复制后原样保留。
     */
    internal fun copyVerified(src: File, dest: File): Boolean {
        if (!src.exists() || dest.exists()) return false
        val tmp = File(dest.parentFile, dest.name + ".migrating")
        runCatching { tmp.deleteRecursively() }
        return try {
            copyTree(src, tmp)
            if (!sameTree(src, tmp)) {
                tmp.deleteRecursively()
                return false
            }
            if (!tmp.renameTo(dest)) {
                tmp.deleteRecursively()
                return false
            }
            true
        } catch (e: Exception) {
            Timber.w(e, "base migration copy failed: %s", src.name)
            runCatching { tmp.deleteRecursively() }
            false
        }
    }

    private fun copyTree(src: File, dest: File) {
        if (src.isDirectory) {
            dest.mkdirs()
            val children = src.listFiles()
                ?: throw IllegalStateException("cannot list ${src.name}")
            for (child in children) copyTree(child, File(dest, child.name))
        } else {
            dest.parentFile?.mkdirs()
            src.inputStream().use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
        }
    }

    /** 两棵树逐文件一致：相对路径集合、大小、SHA-256 全等。 */
    internal fun sameTree(a: File, b: File): Boolean {
        fun snapshot(root: File): Map<String, String> {
            if (root.isFile) {
                return mapOf("" to "${root.length()}:${DigestUtil.sha256Hex(root)}")
            }
            val out = mutableMapOf<String, String>()
            root.walkTopDown().forEach { entry ->
                if (entry == root) return@forEach
                val rel = entry.relativeTo(root).path
                out[rel] = if (entry.isDirectory) {
                    "dir"
                } else {
                    "${entry.length()}:${DigestUtil.sha256Hex(entry)}"
                }
            }
            return out
        }
        return runCatching { snapshot(a) == snapshot(b) }.getOrDefault(false)
    }

    /** 源存在且目标不存在时复制（校验同 copyVerified），其余不动。 */
    private fun copyIfAbsent(src: File, dest: File) {
        if (src.isFile && !dest.exists()) copyVerified(src, dest)
    }

    /**
     * default.custom.yaml 启用表里的 wanxiang_lite 换成 wanxiang。
     * 只改 schema_list 段内的条目行，其余内容原样；无文件或无命中
     * 时不动。写盘走 tmp + rename，失败保留原文件。
     */
    internal fun rewriteDefaultCustom(dir: File) {
        val file = File(dir, "default.custom.yaml")
        if (!file.isFile) return
        val text = runCatching { file.readText() }.getOrNull() ?: return
        val rewritten = rewriteSchemaListText(text)
        if (rewritten == text) return
        val tmp = File(dir, file.name + ".tmp")
        runCatching {
            tmp.writeText(rewritten)
            if (!tmp.renameTo(file)) tmp.delete()
        }.onFailure { runCatching { tmp.delete() } }
    }

    /** schema_list 条目改写（纯函数）：wanxiang_lite → wanxiang，去重保序。 */
    internal fun rewriteSchemaListText(text: String): String {
        val seen = mutableSetOf<String>()
        var schemaListIndent = -1
        return text.lineSequence().map { line ->
            val trimmed = line.trim()
            val indent = line.length - line.trimStart().length
            if (trimmed == "schema_list:") {
                schemaListIndent = indent
                return@map line
            }
            if (schemaListIndent < 0) return@map line
            if (trimmed.isNotEmpty() && indent <= schemaListIndent &&
                !trimmed.startsWith("-")
            ) {
                // 离开 schema_list 段，后面的列表不再改写
                schemaListIndent = -1
                return@map line
            }
            val id = when {
                trimmed.startsWith("- schema:") ->
                    trimmed.removePrefix("- schema:").trim().trim('"', '\'')
                trimmed.startsWith("- ") ->
                    trimmed.removePrefix("- ").trim().trim('"', '\'')
                else -> null
            }
            if (id == null) {
                line
            } else {
                val mapped = if (id == LITE_DICT) BASE_DICT else id
                if (!seen.add(mapped)) {
                    // 改写后与已有条目重复：整行注释掉，保留痕迹可回滚
                    "# $line"
                } else if (mapped != id) {
                    line.replace(LITE_DICT, BASE_DICT)
                } else {
                    line
                }
            }
        }.joinToString("\n", postfix = if (text.endsWith("\n")) "\n" else "")
    }

    /** 启用 id 列表改写（纯函数）：wanxiang_lite → wanxiang，去重保序。 */
    internal fun rewriteEnabledIds(ids: List<String>): List<String> =
        ids.map { if (it == LITE_DICT) BASE_DICT else it }.distinct()

    /** 启用偏好全键改写：全局键与各目录键，含 wanxiang_lite 的都换。 */
    private fun rewriteEnabledPrefs(context: Context) {
        val prefs = context.getSharedPreferences(
            SchemaManager.PREFS_NAME, Context.MODE_PRIVATE,
        )
        val editor = prefs.edit()
        var changed = false
        for ((key, value) in prefs.all) {
            if (value !is String) continue
            if (!key.startsWith(SchemaManager.KEY_ENABLED_IDS)) continue
            val ids = value.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            val rewritten = rewriteEnabledIds(ids)
            if (rewritten != ids) {
                editor.putString(key, rewritten.joinToString(","))
                changed = true
            }
        }
        if (changed) editor.apply()
    }
}
