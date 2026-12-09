package com.jobeen.ime.base.update

import android.content.SharedPreferences
import com.jobeen.ime.base.ngram.DownloadResult
import java.io.File
import java.lang.reflect.Proxy
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * B-L4（版本比较）／B-L5（内置版本兜底）／B-M6（临时包清理）／
 * B-M3（中断恢复按根修复）。
 */
class WanxiangUpdateManagerTest {

    private fun runWithTempDir(block: (File) -> Unit) {
        val root = Files.createTempDirectory("wum-test-").toFile()
        try {
            block(root)
        } finally {
            root.deleteRecursively()
        }
    }

    // ---- B-L4 ----

    @Test
    fun compareVersions_prereleaseIsLessThanRelease() {
        assertTrue(WanxiangUpdateManager.compareVersions("v18.1.12-rc1", "v18.1.12") < 0)
        assertTrue(WanxiangUpdateManager.compareVersions("v18.1.12", "v18.1.12-rc1") > 0)
        assertTrue(WanxiangUpdateManager.compareVersions("v18.1.12-rc1", "v18.1.12-rc2") < 0)
        assertTrue(WanxiangUpdateManager.compareVersions("1.1.18-beta", "1.1.18") < 0)
    }

    @Test
    fun compareVersions_plainNumericUnchanged() {
        assertEquals(0, WanxiangUpdateManager.compareVersions("v18.1.7", "18.1.7"))
        assertTrue(WanxiangUpdateManager.compareVersions("18.1.7", "18.1.6") > 0)
        assertTrue(WanxiangUpdateManager.compareVersions("1.0", "1.0.1") < 0)
        assertTrue(WanxiangUpdateManager.compareVersions("LTS", "18.1.7") < 0)
    }

    // ---- B-L5 ----

    @Test
    fun builtinVersion_matchesBundledResource() {
        // resource.zip 内 shared/version.txt 为 18.2.4
        // （D-L3：内置已升 .14，常量曾滞后一版停在 v18.1.12；
        //  换包时须同步改此钉住值，.12 换 18.2.4 时漏改、靠旧 BuildConfig 才过）
        assertEquals("v18.2.4", WanxiangUpdateManager.BUILTIN_SCHEMA_VERSION)
    }

    // ---- B-M6 ----

    @Test
    fun deleteTempPackageFiles_removesOnlyNamedVariant() {
        runWithTempDir { workDir ->
            for (name in listOf("rime-wanxiang-lite.zip", "rime-wanxiang-base.zip", "rime-wanxiang-pure.zip")) {
                File(workDir, name).writeText("zip")
                File(workDir, "$name.part").writeText("part")
            }
            File(workDir, "keep.txt").writeText("keep")
            WanxiangUpdateManager.deleteTempPackageFiles(workDir, "rime-wanxiang-base.zip")
            assertFalse(File(workDir, "rime-wanxiang-base.zip").exists())
            assertFalse(File(workDir, "rime-wanxiang-base.zip.part").exists())
            assertTrue(File(workDir, "rime-wanxiang-lite.zip").exists())
            assertTrue(File(workDir, "rime-wanxiang-lite.zip.part").exists())
            assertTrue(File(workDir, "rime-wanxiang-pure.zip").exists())
            assertTrue(File(workDir, "rime-wanxiang-pure.zip.part").exists())
            assertTrue(File(workDir, "keep.txt").exists())
        }
    }

    // ---- B-M3（按根修复；目录枚举本身在 recoverInterruptedUpdateInternal 内） ----

    @Test
    fun recoverDictsRoot_missingDictsRestoresTrash() {
        runWithTempDir { root ->
            val trash = File(root, "dicts.trash").apply { mkdirs() }
            File(trash, "wanxiang.dict.yaml").writeText("dict")
            WanxiangUpdateManager.recoverDictsRoot(root)
            assertTrue(File(root, "dicts/wanxiang.dict.yaml").isFile)
            assertFalse(File(root, "dicts.trash").exists())
        }
    }

    @Test
    fun recoverDictsRoot_dictsPresentDeletesTrash() {
        runWithTempDir { root ->
            File(root, "dicts").apply { mkdirs() }
            File(root, "dicts/current.dict.yaml").writeText("current")
            File(root, "dicts.trash").apply { mkdirs() }
            File(root, "dicts.trash/old.dict.yaml").writeText("old")
            WanxiangUpdateManager.recoverDictsRoot(root)
            assertTrue(File(root, "dicts/current.dict.yaml").isFile)
            assertFalse(File(root, "dicts.trash").exists())
        }
    }

    @Test
    fun recoverDictsRoot_clearsStagingAndIsNoopWhenClean() {
        runWithTempDir { root ->
            File(root, "dicts").apply { mkdirs() }
            File(root, "dicts.staging").apply { mkdirs() }
            File(root, "dicts.staging/x.dict.yaml").writeText("x")
            WanxiangUpdateManager.recoverDictsRoot(root)
            assertFalse(File(root, "dicts.staging").exists())
            assertTrue(File(root, "dicts").isDirectory)
            // 再跑一次：干净状态无操作、不抛错
            WanxiangUpdateManager.recoverDictsRoot(root)
            assertTrue(File(root, "dicts").isDirectory)
        }
    }

    // ---- B1（apply 阶段异常不得穿透到调用方）----

    /**
     * B1：downloadAndApply 永不向调用方抛异常（取消除外），失败一律
     * 报 FAILED。JVM 单测里 ImeApplication 未创建，入口守门求值
     * DataManager.userDataDir 即抛 IllegalStateException——修复前
     * 该异常穿透到 workScope.launch（MainScope 子协程）即崩进程，
     * 修复后转为 FAILED。本用例不触网：无更新可下（本地已是远端版、
     * 模型无更新），抛错点在入口守门、下载之前。
     *
     * 局限（diagnosing-bugs：无正确接缝）：落盘 rename 本身的失败
     * 路径在本套件里无法驱动——包地址写死 GitHub、目标目录走
     * DataManager 全局状态；那条路由由 downloadAndApply 的边界
     * 兜底＋与 GramModelDownloader 一致的 rename 布尔处理覆盖。
     * 另：本用例是套件里唯一触发 DataManager 类初始化的测试，
     * 其余测试均不碰 DataManager（UserFilesTest 只在注释里提及），
     * 故类初始化失败不会污染其他测试。
     */
    @Test
    fun downloadAndApply_neverThrows_reportsFailed() = runBlocking {
        val prefs = Proxy.newProxyInstance(
            javaClass.classLoader,
            arrayOf<Class<*>>(SharedPreferences::class.java),
        ) { _, method, _ ->
            // 本路径在抛错前不读 prefs；按返回类型给缺省值，防拆箱 NPE。
            when (method.returnType.name) {
                "boolean" -> false
                "int" -> 0
                "long" -> 0L
                "float" -> 0f
                else -> null
            }
        } as SharedPreferences
        val info = WanxiangUpdateManager.UpdateInfo(
            schemaRemoteVersion = "v18.2.3",
            schemaLocalVersion = "v18.2.3",
            gramRemotePublishedAt = "2026-01-01T00:00:00Z",
            gramLocalPublishedAt = "2026-01-01T00:00:00Z",
            dictRemoteFingerprint = null,
            gramRemoteFingerprint = null,
            gramUpdateAvailable = false,
        )
        val cacheDir = Files.createTempDirectory("wum-b1-").toFile()
        try {
            val result = WanxiangUpdateManager.downloadAndApply(prefs, info, cacheDir)
            assertEquals(DownloadResult.FAILED, result)
        } finally {
            cacheDir.deleteRecursively()
        }
    }
}
