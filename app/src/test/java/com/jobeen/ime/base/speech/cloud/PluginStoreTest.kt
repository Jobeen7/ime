// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.base.speech.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** 内存偏好（单测替身，生产用 SharedPrefsStore）。 */
class MapPrefsStore : PrefsStore {
    private val strings = HashMap<String, String>()
    private val booleans = HashMap<String, Boolean>()

    override fun getString(key: String, default: String?): String? = strings[key] ?: default
    override fun putString(key: String, value: String?) {
        if (value == null) strings.remove(key) else strings[key] = value
    }

    override fun getBoolean(key: String, default: Boolean): Boolean = booleans[key] ?: default
    override fun putBoolean(key: String, value: Boolean) {
        booleans[key] = value
    }

    override fun remove(key: String) {
        strings.remove(key)
        booleans.remove(key)
    }

    override fun keys(): Set<String> = strings.keys + booleans.keys
}

/** 内存密钥（单测替身；生产用 KeystoreSecretStore，真机验往返）。 */
class MapSecretStore : SecretStore {
    private val values = HashMap<String, String>()
    override fun put(pluginId: String, field: String, value: String) {
        values["$pluginId/$field"] = value
    }

    override fun get(pluginId: String, field: String): String? = values["$pluginId/$field"]

    override fun clear(pluginId: String, field: String) {
        values.remove("$pluginId/$field")
    }
    override fun deleteForPlugin(pluginId: String) {
        values.keys.removeAll { it.startsWith("$pluginId/") }
    }

    override fun has(pluginId: String, field: String): Boolean =
        values.containsKey("$pluginId/$field")
}

/** 插件库：导入确认门、静默升级、差异、卸载。 */
class PluginStoreTest {

    private fun tempDir(): File = Files.createTempDirectory("plugin-store-test").toFile()

    private fun script(
        id: String = "example.asr",
        hosts: String = "'asr.example.com'",
        rate: Int = 16000,
    ): ByteArray = """
        register({
          id: '$id',
          version: '1.0',
          hosts: [$hosts],
          features: [{ type: 'voice.asr', sampleRate: $rate }],
          settings: [{ key: 'api_key', type: 'secret', label: '密钥' }],
          auth: [{ header: 'Authorization', field: 'api_key', prefix: 'Bearer ' }]
        });
        function start(ctx) {}
        function audio(ctx) { cb.partial('hi'); }
        function stop(ctx) {}
    """.trimIndent().toByteArray(Charsets.UTF_8)

    @Test
    fun import_newPluginNeedsConfirmation_thenInstalls() {
        val store = PluginStore(tempDir(), MapPrefsStore())
        val first = store.importScript(script())
        val pending = first as? PluginStore.ImportResult.NeedsConfirmation
            ?: error("expected NeedsConfirmation, got $first")
        assertNull(pending.diff)
        val installed = store.confirmInstall(pending.meta, script())
        assertEquals("example.asr", installed.meta.id)
        assertEquals(listOf("example.asr"), store.list().map { it.id })
        assertNotNull(store.get("example.asr"))
    }

    @Test
    fun import_identicalReimportUpgradesSilently() {
        val store = PluginStore(tempDir(), MapPrefsStore())
        val pending = store.importScript(script()) as PluginStore.ImportResult.NeedsConfirmation
        store.confirmInstall(pending.meta, script())
        val second = store.importScript(script())
        val installed = second as? PluginStore.ImportResult.Installed
            ?: error("expected silent upgrade, got $second")
        assertTrue(installed.upgraded)
    }

    @Test
    fun import_hostGrowthNeedsConfirmationWithDiff() {
        val store = PluginStore(tempDir(), MapPrefsStore())
        val pending = store.importScript(script()) as PluginStore.ImportResult.NeedsConfirmation
        store.confirmInstall(pending.meta, script())
        val grown = store.importScript(script(hosts = "'asr.example.com', 'extra.example.com'"))
        val needs = grown as? PluginStore.ImportResult.NeedsConfirmation
            ?: error("expected NeedsConfirmation, got $grown")
        assertEquals(listOf("extra.example.com"), needs.diff?.hostsAdded)
    }

    @Test
    fun import_rejectsOversize_noRegister_badId_badRate() {
        val store = PluginStore(tempDir(), MapPrefsStore())
        assertEquals(
            PluginStore.ImportResult.Failed(PluginImportError.TOO_LARGE),
            store.importScript(ByteArray(PluginContract.MAX_SCRIPT_BYTES + 1)),
        )
        assertEquals(
            PluginStore.ImportResult.Failed(PluginImportError.NO_PLUGIN),
            store.importScript("var x = 1;".toByteArray()),
        )
        assertEquals(
            PluginStore.ImportResult.Failed(PluginImportError.INVALID_ID),
            store.importScript(script(id = "-bad")),
        )
        assertEquals(
            PluginStore.ImportResult.Failed(PluginImportError.UNSUPPORTED_SAMPLE_RATE),
            store.importScript(script(rate = 8000)),
        )
    }

    @Test
    fun import_infiniteLoopGetter_failsWithinBudget() {
        // 元数据提取读 id 触发脚本 getter：必须在元数据预算内
        // 被打断并判导入失败，不得挂死导入线程（F-525db3e196）。
        val store = PluginStore(tempDir(), MapPrefsStore())
        val evil = """
            register({
              get id() { while (true) {} },
              version: '1.0',
              hosts: ['asr.example.com'],
              features: [{ type: 'voice.asr', sampleRate: 16000 }]
            });
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val started = System.nanoTime()
        val result = store.importScript(evil)
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertEquals(
            PluginStore.ImportResult.Failed(PluginImportError.LOAD_FAILED),
            result,
        )
        assertTrue("getter must abort near budget, took ${elapsedMs}ms", elapsedMs < 10_000)
    }

    @Test
    fun import_oversizeMetadataArrays_rejectedBeforeExtraction() {
        // 超契约上限的数组在提取迭代前即拒（F-525db3e196）：
        // hosts／settings／auth 任一超限都判导入失败，不挂、不装。
        val store = PluginStore(tempDir(), MapPrefsStore())
        fun metaScript(extra: String): ByteArray = """
            register({
              id: 'example.asr',
              version: '1.0',
              hosts: ['asr.example.com'],
              features: [{ type: 'voice.asr', sampleRate: 16000 }],
              $extra
            });
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val cases = listOf(
            // hosts 超限（33 > 32，填满的数组而非稀疏数组）
            """
            register({
              id: 'example.asr', version: '1.0',
              hosts: Array(100000).fill('asr.example.com'),
              features: [{ type: 'voice.asr', sampleRate: 16000 }]
            });
            """.trimIndent().toByteArray(Charsets.UTF_8),
            metaScript(
                "settings: Array(100000).fill(" +
                    "{ key: 'api_key', type: 'secret', label: 'x' })",
            ),
            metaScript(
                "settings: [{ key: 'api_key', type: 'secret', label: 'x' }]," +
                    "auth: Array(1000).fill(" +
                    "{ header: 'Authorization', field: 'api_key' })",
            ),
            metaScript(
                "features: Array(1000).fill({ type: 'voice.asr', sampleRate: 16000 })",
            ),
        )
        for ((index, bytes) in cases.withIndex()) {
            val result = store.importScript(bytes)
            assertTrue(
                "case $index must fail import, got $result",
                result is PluginStore.ImportResult.Failed,
            )
        }
        assertTrue(store.list().isEmpty())
    }

    @Test
    fun secretClear_removesOnlyThatField() {
        val secrets = MapSecretStore()
        secrets.put("example.asr", "api_key", "fixture-secret")
        secrets.put("example.asr", "other_key", "fixture-other")
        secrets.clear("example.asr", "api_key")
        assertFalse(secrets.has("example.asr", "api_key"))
        assertTrue(secrets.has("example.asr", "other_key"))
    }

    @Test
    fun uninstall_clearsDir_preferred_settings_secrets() {
        val dir = tempDir()
        val prefs = MapPrefsStore()
        val secrets = MapSecretStore()
        val store = PluginStore(dir, prefs)
        val pending = store.importScript(script()) as PluginStore.ImportResult.NeedsConfirmation
        store.confirmInstall(pending.meta, script())
        store.setPreferred("example.asr")
        store.setSetting("example.asr", "model", "a")
        secrets.put("example.asr", "api_key", "fixture-secret")
        assertTrue(File(dir, "cloud_plugins/example.asr").exists())
        store.uninstall("example.asr", secrets)
        assertFalse(File(dir, "cloud_plugins/example.asr").exists())
        assertNull(store.getPreferred())
        assertFalse(secrets.has("example.asr", "api_key"))
        assertTrue(store.getSettings("example.asr").isEmpty())
    }

    // B-L1：原子写盘——安装后不留 .tmp 残留，脚本与元数据双双完整；
    // 只有脚本、无元数据的孤儿目录不可见。
    @Test
    fun writeInstall_atomic_noTmpResidue() {
        val dir = tempDir()
        val store = PluginStore(dir, MapPrefsStore())
        val seeded = store.seedBuiltin(script(id = "builtin.test"))
        assertTrue(seeded is PluginStore.SeedResult.Seeded)
        val pluginDir = File(dir, "cloud_plugins/builtin.test")
        assertTrue(File(pluginDir, "plugin.js").isFile)
        assertTrue(File(pluginDir, "meta.json").isFile)
        assertFalse(File(pluginDir, "plugin.js.tmp").exists())
        assertFalse(File(pluginDir, "meta.json.tmp").exists())
        assertNotNull(store.get("builtin.test"))
        assertEquals(listOf("builtin.test"), store.list().map { it.id })
    }

    @Test
    fun orphanScriptWithoutMeta_isInvisible() {
        val dir = tempDir()
        val store = PluginStore(dir, MapPrefsStore())
        val pluginDir = File(dir, "cloud_plugins/orphan.asr").apply { mkdirs() }
        File(pluginDir, "plugin.js").writeText("register({});")
        assertNull(store.get("orphan.asr"))
        assertTrue(store.list().isEmpty())
    }
}
