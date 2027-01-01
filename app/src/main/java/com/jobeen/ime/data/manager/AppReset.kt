package com.jobeen.ime.data.manager

import android.content.Context
import androidx.room.RoomDatabase
import com.jobeen.ime.base.speech.cloud.PluginStore
import com.jobeen.ime.base.update.WanxiangUpdateManager
import com.jobeen.ime.data.database.AppDatabase
import com.jobeen.ime.data.database.ClipboardDatabase
import com.jobeen.ime.engine.rime.daemon.RimeDaemon
import com.jobeen.ime.engine.rime.data.DataManager
import com.jobeen.ime.input.stats.InputStats
import com.jobeen.ime.ui.theme.prism.PrismPaletteStore
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 重置应用设置：回到默认安装状态（初始状态）。
 *
 * 锁死范围（Lee 2026-10-24 定，多目录模型下重定 2026-10-25）：
 * - 只有内置 Base（tools/wanxiang-builtin/default.yaml schema_list 顺序）
 * - 所有设置回默认（白名单内 SharedPreferences 清空后重写启用表）
 * - 全部方案目录清掉（方案目录根的全部孩子：自装方案文件、登记、
 *   各目录学习词 LevelDB 全部随目录删除；当前目录指针随偏好清空
 *   回落初始目录，初始目录本身不预建——引擎在空目录上启动即回 Base）
 * - WebDAV 绑定清掉（属偏好，随白名单清空而清；同步 UUID 随之作废，
 *   旧远端文件夹不自动删除，下次同步生成新 UUID）
 * - 学习词清零（各目录用户词库 LevelDB 随目录删除而清）
 * - 数据库全清（F-272c3c9ef9）：剪贴板历史与分组、常用语、候选
 *   偏好、AI 服务商（含 token）与对话、军师记忆（笔记/联系人/
 *   历史）整表清空并 VACUUM 物理擦除；输入统计（含终身字数）
 *   一并清。默认种子（常用语/AI 服务商）随 seeded 标记清除在
 *   下次访问时按默认安装状态重新播种。
 * 刻意不动：shared/（内置 Base 数据住在这里，删了就没兜底）、
 * 语音模型文件（下载的大文件，不是设置与个人数据）、
 * cacheDir（临时文件）。顺序：先删方案目录根的孩子（失败即中止，
 * 不动偏好），再清数据库与统计，再清偏好、写回启用表，最后重启引擎（新引擎在空初始目录上启动，shared 层
 * Base 即为全部可用方案）。
 */
object AppReset {
    /** 内置 Base 方案集，顺序与默认 default.yaml 的 schema_list 一致。 */
    val BUILTIN_BASE_IDS = listOf("wanxiang_t9", "wanxiang", "wanxiang_english", "wanxiang_mixedcode")

    /**
     * 重置时清空的偏好文件名白名单（只列全树实际存在的，不凭空编造；
     * 公开常量直接引用，私有常量以字面值列出并注明归属对象）。
     * 不在白名单的文件不动。新增 SharedPreferences 文件时请检查是否要豁免：
     * 应随重置回默认的加进白名单，应在重置后保留的不要加。
     */
    val RESET_PREFS_NAMES: Set<String> = setOf(
        // 设置 / 方案目录 / 导入登记
        KeyboardManager.PREFS_NAME, // keyboard_settings
        SchemaManager.PREFS_NAME, // schema_settings
        SchemeDirs.PREFS_NAME, // scheme_dirs
        SchemeDownload.PREFS_NAME, // scheme_download
        SchemePackageImport.PREFS_NAME, // scheme_import
        CandidateManager.PREFS_NAME, // candidate_settings
        RimeSyncPrefs.PREFS_NAME, // rime_sync：WebDAV 同步 UUID 与绑定
        WanxiangUpdateManager.PREFS_NAME, // wanxiang_update：方案更新本地记录
        "clipboard_settings", // ClipboardManager 私有 PREFS_NAME：剪贴板设置
        "phrase_prefs", // PhraseManager 私有 PREFS_NAME：常用语设置
        "deleted_words", // DeletedWordsStore 私有 PREFS_NAME：删词记录
        "speech_client", // SherpaSpeechClient 私有 PREFS_NAME：语音设置
        "speech_model_prefs", // ModelDownloader 私有 PREFS_NAME：语音模型
        "user_dict_sync", // UserDictPrefs 私有 PREFS_NAME：用户词同步绑定
        "db_maintenance", // AppDatabase 私有 MAINTENANCE_PREFS：数据库维护
        // 皮肤 / 外观 / 云端语音 / FAB（审查补齐：此前重置漏清，皮肤
        // 残留会导致重置后旧皮肤仍生效）
        "skin_library", // SkinLibraryPrefs 私有 PREFS_NAME：皮肤库偏好（字面值避包循环：同值公开常量在 SkinColorMode，而 SkinColorMode 引用 KeyboardManager）
        "appearance_settings", // AppAppearance 公开 PREFS_NAME：外观设置（字面值避包循环：AppAppearance 引用 KeyboardManager）
        "symbol_bar", // SharedPrefsSymbolBarTypeStore 私有 PREFS_NAME：符号栏类型
        "skin_keyboard_type", // SkinTypePrefs 私有 PREFS_NAME：按皮肤隔离的键盘类型记忆
        "app_symbol_bar", // AppSymbolBarTypeStore 私有 PREFS_NAME：应用级符号栏类型记忆（与 symbol_bar 是两个文件，勿去重）
        PluginStore.PREFS_NAME, // cloud_voice：云端语音插件凭据与选择
        "jime_fab", // FAB 栈直写 getSharedPreferences("jime_fab")：FAB 位置（无 PREFS_NAME 常量）
        // 审计补齐（F-272c3c9ef9）：此前漏清，重置后 AI/记忆/菜单
        // 设置与播种标记残留，与「默认安装状态」承诺不符
        "ai_prefs", // AiRepository 私有 PREFS_NAME：AI 设置与 seeded 标记（清后默认服务商重新播种）
        "jev_memory_prefs", // JevMemoryRepository 私有 PREFS_NAME：军师记忆设置
        "keyboard_menu", // KeyboardMenuConfig 公开 PREFS_NAME：键盘菜单增删排序
        "prism_appearance", // PrismPaletteStore 私有 PREFS：外观配色选择（内存态另由 reset() 回默认）
        "mcp_server", // McpPrefs 偏好：AI 接口开关/权限/Key/统计（重置后 Key 作废、默认关）
    )

    suspend fun resetToInitialState(context: Context): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val root = DataManager.schemeDirsRoot
                val failures = mutableListOf<String>()
                // 方案目录恒 mkdirs，故 listFiles() 为 null 只可能是 IO 错误：
                // 此时不得静默跳过删目录又继续清偏好，直接中止。
                val children = root.listFiles()
                    ?: throw IOException("无法列出方案目录")
                children.forEach { child ->
                    if (!child.deleteRecursively()) failures += child.name
                }
                if (failures.isNotEmpty()) {
                    throw IOException("无法清除：${failures.joinToString("、")}")
                }
                // 数据库与输入统计全清（F-272c3c9ef9）：失败即抛、
                // 重置判失败，不留「报成功但剪贴板/AI token 还在」。
                clearDatabases(context)
                if (!InputStats.clearAllForReset(context.filesDir)) {
                    throw IOException("无法清除输入统计")
                }
                val prefsDir = File(context.applicationInfo.dataDir, "shared_prefs")
                // 偏好目录存在却列不出文件时不得静默照常清偏好：此时无法
                // 确认盘上偏好状态，直接失败（仍走原 Result 口径，不改
                // 签名、调用方不动）；目录本身不存在则无偏好可清，直接通过。
                if (prefsDir.exists() && prefsDir.listFiles() == null) {
                    throw IOException("无法列出偏好目录")
                }
                // 偏好清除返回值不得忽略（D-M11）：commit 失败即偏好未清，
                // 静默继续会让重置报成功、旧设置却还在——失败即中止，
                // 由 Result 失败口径上报调用方。
                val failedPrefs = mutableListOf<String>()
                for (name in RESET_PREFS_NAMES) {
                    val cleared = context.getSharedPreferences(name, Context.MODE_PRIVATE)
                        .edit().clear().commit()
                    if (!cleared) failedPrefs += name
                }
                if (failedPrefs.isNotEmpty()) {
                    throw IOException("偏好清除失败：${failedPrefs.joinToString("、")}")
                }
                // 删词内存缓存失效（D-M11）：偏好已清，不丢缓存的话
                // DeletedWordsStore 会继续按旧记录过滤候选、直到进程重启。
                DeletedWordsStore.invalidate()
                // 外观配色内存态回默认（prism_appearance 已清，
                // 不调 reset 的话旧配色在进程内继续生效）
                PrismPaletteStore.reset(context)
                // 偏好已清（白名单内）：当前目录回落初始目录；启用表写初始目录键 + 镜像。
                SchemeDirs.setCurrentDirName(context, SchemeDirs.INITIAL_DIR)
                val schemaPrefs = context.getSharedPreferences(
                    SchemaManager.PREFS_NAME,
                    Context.MODE_PRIVATE,
                )
                SchemaManager.saveEnabledIds(schemaPrefs, SchemeDirs.INITIAL_DIR, BUILTIN_BASE_IDS)
                RimeDaemon.restartRime()
            }
        }

    /**
     * 两库整表清空＋物理擦除（F-272c3c9ef9）：主库（常用语、候选
     * 偏好、AI 七表含 token、军师记忆三表）与剪贴板库（历史与
     * 分组）clearAllTables 后 VACUUM——只删行的话全文仍留在
     * 空闲页与 WAL 里。内存缓存同步失效：候选偏好、常用语输入码、
     * 剪贴板提示态。调用方在 IO 线程（clearAllTables 禁主线程）。
     */
    private fun clearDatabases(context: Context) {
        val appDb = AppDatabase.getInstance(context)
        val clipDb = ClipboardDatabase.getInstance(context)
        appDb.clearAllTables()
        clipDb.clearAllTables()
        vacuum(appDb)
        vacuum(clipDb)
        CandidatePreferCache.invalidate()
        PhraseManager.invalidateShortcutCache()
        ClipboardManager.clearPromptStateForReset()
    }

    /** VACUUM 重建库文件＋截断 WAL（与 AppDatabase 同口径）。 */
    private fun vacuum(db: RoomDatabase) {
        val sqlite = db.openHelper.writableDatabase
        sqlite.execSQL("VACUUM")
        sqlite.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
    }
}
