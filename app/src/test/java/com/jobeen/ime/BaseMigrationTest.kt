package com.jobeen.ime

import com.jobeen.ime.data.manager.BaseMigration
import com.jobeen.ime.engine.rime.data.userdict.WebDavSync
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lite→Base 用户词迁移守卫：复制校验、原库保留回滚、双库待合并、
 * 自带方案集不动、启用表改写、同步跳过回滚库。
 */
class BaseMigrationTest {

    private fun tempDir(): File = Files.createTempDirectory("base-migration").toFile()

    private fun writeUserDb(dir: File, name: String, content: String) {
        val db = File(dir, "$name.userdb").apply { mkdirs() }
        File(db, "000001.ldb").writeText(content)
        File(db, "CURRENT").writeText("MANIFEST-000001\n")
    }

    @Test
    fun liteOnly_copiedVerified_originalKept() {
        val dir = tempDir()
        writeUserDb(dir, "wanxiang_lite", "user-words-19812")
        File(dir, "wanxiang_lite.userdb.txt").writeText("snapshot\n")
        File(dir, "wanxiang_lite.custom.yaml").writeText("patch: {}\n")
        File(dir, "default.custom.yaml").writeText(
            "patch:\n  schema_list:\n    - schema: wanxiang_t9\n    - schema: wanxiang_lite\n",
        )
        assertEquals(BaseMigration.DirResult.COPIED, BaseMigration.migrateDir(dir))
        // 目标与源逐文件一致，原库保留作回滚
        assertTrue(
            BaseMigration.sameTree(
                File(dir, "wanxiang_lite.userdb"),
                File(dir, "wanxiang.userdb"),
            ),
        )
        assertEquals(
            "user-words-19812",
            File(dir, "wanxiang_lite.userdb/000001.ldb").readText(),
        )
        assertTrue(File(dir, "wanxiang.userdb.txt").isFile)
        assertTrue(File(dir, "wanxiang.custom.yaml").isFile)
        val custom = File(dir, "default.custom.yaml").readText()
        assertTrue(custom.contains("- schema: wanxiang\n"))
        assertFalse(custom.contains("wanxiang_lite"))
        // 复制的是无调键：留待合并标记等同步转带调；再跑不覆盖
        assertTrue(BaseMigration.hasPendingMerge(dir))
        assertEquals(BaseMigration.DirResult.PENDING_MERGE, BaseMigration.migrateDir(dir))
        BaseMigration.clearPendingMerge(dir)
        assertEquals(BaseMigration.DirResult.SKIPPED, BaseMigration.migrateDir(dir))
    }

    @Test
    fun bothExist_pendingMerge_neitherOverwritten() {
        val dir = tempDir()
        writeUserDb(dir, "wanxiang_lite", "lite-words")
        writeUserDb(dir, "wanxiang", "base-words")
        assertEquals(BaseMigration.DirResult.PENDING_MERGE, BaseMigration.migrateDir(dir))
        assertEquals("lite-words", File(dir, "wanxiang_lite.userdb/000001.ldb").readText())
        assertEquals("base-words", File(dir, "wanxiang.userdb/000001.ldb").readText())
        assertTrue(BaseMigration.hasPendingMerge(dir))
    }

    @Test
    fun migratedBothExist_repairMergeOnce_thenSkipped() {
        // .24.5 默认选中回滚旧库，迁移后造的词只进 wanxiang_lite：
        // 已迁移标记不能再挡住补合并，双库并存须重新留待合并标记。
        val dir = tempDir()
        writeUserDb(dir, "wanxiang_lite", "lite-words-plus-new")
        writeUserDb(dir, "wanxiang", "base-words")
        File(dir, BaseMigration.MIGRATED_MARKER).writeText("copied\n")
        assertEquals(BaseMigration.DirResult.PENDING_MERGE, BaseMigration.migrateDir(dir))
        assertTrue(BaseMigration.hasPendingMerge(dir))
        // 同步合并核对通过清标记后，后续启动不再重复补合并，旧库保留
        BaseMigration.clearPendingMerge(dir)
        assertFalse(BaseMigration.hasPendingMerge(dir))
        assertEquals(BaseMigration.DirResult.SKIPPED, BaseMigration.migrateDir(dir))
        assertEquals(
            "lite-words-plus-new",
            File(dir, "wanxiang_lite.userdb/000001.ldb").readText(),
        )
    }

    @Test
    fun baseOnly_toneRepairPendingOnce() {
        // 只有 Base 一本也要修声调：同步下载曾剥声调，死键在 Base 库里
        val dir = tempDir()
        writeUserDb(dir, "wanxiang", "base-words")
        File(dir, BaseMigration.REPAIR_MERGED_MARKER).writeText("merged\n")
        assertEquals(BaseMigration.DirResult.PENDING_MERGE, BaseMigration.migrateDir(dir))
        BaseMigration.clearPendingMerge(dir)
        assertTrue(File(dir, BaseMigration.TONE_REPAIR_MARKER).isFile)
        assertEquals(BaseMigration.DirResult.SKIPPED, BaseMigration.migrateDir(dir))
    }

    @Test
    fun selfContainedLiteDir_untouched() {
        val dir = tempDir()
        writeUserDb(dir, "wanxiang_lite", "lite-words")
        File(dir, "wanxiang_lite.schema.yaml").writeText("schema:\n  schema_id: wanxiang_lite\n")
        assertEquals(BaseMigration.DirResult.SKIPPED, BaseMigration.migrateDir(dir))
        assertFalse(File(dir, "wanxiang.userdb").exists())
    }

    @Test
    fun noLiteDb_skipped() {
        val dir = tempDir()
        assertEquals(BaseMigration.DirResult.SKIPPED, BaseMigration.migrateDir(dir))
    }

    @Test
    fun rewriteEnabledIds_dedupKeepsOrder() {
        assertEquals(
            listOf("wanxiang_t9", "wanxiang", "wanxiang_english"),
            BaseMigration.rewriteEnabledIds(
                listOf("wanxiang_t9", "wanxiang_lite", "wanxiang", "wanxiang_english"),
            ),
        )
    }

    @Test
    fun rewriteSchemaListText_dedupCommented() {
        val out = BaseMigration.rewriteSchemaListText(
            "patch:\n  schema_list:\n    - schema: wanxiang\n    - schema: wanxiang_lite\n",
        )
        assertTrue(out.contains("#     - schema: wanxiang_lite"))
    }

    @Test
    fun syncSkipsRollbackLiteOnlyWhenBasePresent() {
        assertTrue(
            WebDavSync.isSyncSkippedDict(
                "wanxiang_lite", listOf("wanxiang_lite", "wanxiang"),
            ),
        )
        assertFalse(
            WebDavSync.isSyncSkippedDict("wanxiang_lite", listOf("wanxiang_lite", "en")),
        )
        assertFalse(
            WebDavSync.isSyncSkippedDict("wanxiang", listOf("wanxiang_lite", "wanxiang")),
        )
    }

    @Test
    fun parseExportEntries_maxWeightPerPhraseCode() {
        val file = File(tempDir(), "export.txt")
        file.writeText("# Rime user dictionary export\n你好\tni hao\t5\n你好\tni hao\t9\n世界\tshi jie\t3\n")
        val entries = WebDavSync.parseExportEntries(file)
        assertEquals(2, entries.size)
        assertEquals(9, entries["你好" to "ni hao"])
        assertEquals(3, entries["世界" to "shi jie"])
    }

    @Test
    fun snapshotRemoteFileName_nativeLayout() {
        assertEquals("wanxiang.userdb.txt", WebDavSync.snapshotRemoteFileName("wanxiang"))
    }
}
