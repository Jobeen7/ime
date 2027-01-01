// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.mcp

import android.content.Context
import com.jobeen.ime.BuildConfig
import com.jobeen.ime.base.util.appScope
import com.jobeen.ime.data.keyboard.theme.KeyboardColors
import com.jobeen.ime.data.keyboard.theme.KeyboardTheme
import com.jobeen.ime.data.keyboard.theme.MonetPalette
import com.jobeen.ime.data.manager.EngineDeployState
import com.jobeen.ime.data.manager.KeyboardManager
import com.jobeen.ime.data.manager.SchemeDirs
import com.jobeen.ime.engine.rime.core.RimeConfig
import com.jobeen.ime.engine.rime.daemon.RimeDaemon
import com.jobeen.ime.engine.rime.daemon.RimeSession
import com.jobeen.ime.engine.rime.data.userdict.UserDictManager
import com.jobeen.ime.engine.rime.data.userdict.UserDictPrefs
import com.jobeen.ime.input.stats.InputStats
import com.jobeen.ime.skin.library.SkinColorMode
import com.jobeen.ime.skin.library.SkinLibraryPrefs
import com.jobeen.ime.ui.FabActions
import com.jobeen.ime.ui.FabSyncState
import java.io.File
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * MCP 工具执行侧：把 [MCP_TOOLS] 的每个工具接到现有代码路径。
 *
 * 口径：读状态只读现有单源（偏好／引擎会话／统计快照）；写操作
 * 一律走与界面同一入口（皮肤页点卡的写槽、FAB 部署／同步、
 * 造词页的合并导入），不在此另造一套。剪贴板、军师记忆、
 * 密码框内容没有任何工具触及。
 */
class McpToolExecutor(private val context: Context) {

    /** 进程级引擎会话（与 FAB 会话同口径：按名共享，不随页面销毁）。 */
    private val session: RimeSession by lazy { RimeDaemon.createSession(SESSION_NAME) }

    suspend fun execute(name: String, args: JsonObject): McpToolResult = when (name) {
        "get_status" -> getStatus()
        "get_version" -> McpToolResult(
            jsonText {
                put("app", "Jime")
                put("version", BuildConfig.VERSION_NAME)
                put("versionCode", BuildConfig.VERSION_CODE)
                put("rimeVersion", BuildConfig.RIME_VERSION)
                put("builtinSchemaVersion", BuildConfig.BUILTIN_SCHEMA_VERSION)
            },
        )
        "list_schemas" -> listSchemas()
        "get_skin" -> McpToolResult(skinJson().toString())
        "get_input_stats" -> getInputStats()
        "set_skin" -> setSkin(args)
        "deploy" -> deploy()
        "sync_user_words" -> syncUserWords()
        "list_user_dicts" -> listUserDicts()
        "search_user_words" -> searchUserWords(args)
        "add_user_word" -> addUserWord(args)
        else -> McpToolResult("未知工具：$name", isError = true)
    }

    private suspend fun getStatus(): McpToolResult {
        val currentSchemaId = withTimeoutOrNull(ENGINE_TIMEOUT_MS) {
            runCatching { session.runOnReady { currentSchema().schemaId } }.getOrNull()
        }
        return McpToolResult(
            jsonText {
                put("app", "Jime")
                put("version", BuildConfig.VERSION_NAME)
                put("versionCode", BuildConfig.VERSION_CODE)
                put("rimeVersion", BuildConfig.RIME_VERSION)
                put("engineReady", currentSchemaId != null)
                if (currentSchemaId != null) put("currentSchemaId", currentSchemaId)
                put("schemeDir", SchemeDirs.currentDirName(context))
                put("skin", skinJson())
                put("deployRunning", EngineDeployState.isRunning())
                put("syncRunning", FabSyncState.isRunning())
            },
        )
    }

    private suspend fun listSchemas(): McpToolResult {
        val result = withTimeoutOrNull(ENGINE_TIMEOUT_MS) {
            runCatching {
                session.runOnReady {
                    enabledSchemata().toList() to currentSchema().schemaId
                }
            }.getOrNull()
        } ?: return McpToolResult("引擎未就绪，稍后再试", isError = true)
        val (schemas, currentId) = result
        return McpToolResult(
            jsonText {
                put("currentSchemaId", currentId)
                putJsonArray("schemas") {
                    for (schema in schemas) {
                        add(
                            buildJsonObject {
                                put("id", schema.id)
                                put("name", schema.name)
                            },
                        )
                    }
                }
            },
        )
    }

    /** 当前皮肤快照：家族由浅/深槽位 id 推导（与皮肤页三张卡同口径）。 */
    private fun skinJson(): JsonObject {
        val themeId = KeyboardManager.Keyboard.getThemeId(context)
        val lightId = KeyboardManager.Keyboard.getLightThemeId(context)
        val darkId = KeyboardManager.Keyboard.getDarkThemeId(context)
        val family = when {
            lightId == KeyboardTheme.BIN_LIGHT_ID && darkId == KeyboardTheme.BIN_DARK_ID ->
                "claude"
            themeId == MonetPalette.ID || lightId == MonetPalette.ID ||
                darkId == MonetPalette.ID -> "monet"
            lightId == KeyboardTheme.LIGHT_DEFAULT_ID &&
                darkId == KeyboardTheme.DARK_DEFAULT_ID -> "default"
            else -> "custom"
        }
        return buildJsonObject {
            put("family", family)
            put("colorMode", SkinLibraryPrefs.getColorMode(context).stored)
            put("themeId", themeId)
            put("lightThemeId", lightId)
            put("darkThemeId", darkId)
        }
    }

    private fun getInputStats(): McpToolResult {
        fun periodJson(period: InputStats.Period): JsonObject {
            val stats = InputStats.snapshot(period)
            return buildJsonObject {
                put("chars", stats.total.chars)
                put("commits", stats.total.commits)
                put("keypresses", stats.total.keypresses)
                put("deletes", stats.total.deletes)
                stats.avgSpeed?.let { put("avgSpeedCharsPerMin", it) }
                stats.accuracy?.let { put("accuracy", it) }
            }
        }
        return McpToolResult(
            jsonText {
                put("today", periodJson(InputStats.Period.DAY))
                put("thisWeek", periodJson(InputStats.Period.WEEK))
                put("thisMonth", periodJson(InputStats.Period.MONTH))
                put("thisYear", periodJson(InputStats.Period.YEAR))
            },
        )
    }

    private fun setSkin(args: JsonObject): McpToolResult {
        val family = args.stringArg("family")
            ?: return McpToolResult("缺少 family 参数", isError = true)
        // 先校验全部参数再落写，避免家族已切换才发现 color_mode 非法。
        val colorMode = args.stringArg("color_mode")?.let { raw ->
            SkinColorMode.entries.firstOrNull { it.stored == raw }
                ?: return McpToolResult("未知深浅模式：$raw", isError = true)
        }
        when (family) {
            // 与皮肤页三张卡逐字同写：默认/Claude 写浅深双槽，
            // 莫奈走 applyFixedTheme（通用 id＋当前模式槽位）。
            "default" -> {
                KeyboardManager.Keyboard.setThemeId(context, KeyboardTheme.DARK_DEFAULT_ID)
                KeyboardManager.Keyboard.setLightThemeId(context, KeyboardTheme.LIGHT_DEFAULT_ID)
                KeyboardManager.Keyboard.setDarkThemeId(context, KeyboardTheme.DARK_DEFAULT_ID)
            }
            "claude" -> {
                KeyboardManager.Keyboard.setThemeId(context, KeyboardTheme.BIN_DARK_ID)
                KeyboardManager.Keyboard.setLightThemeId(context, KeyboardTheme.BIN_LIGHT_ID)
                KeyboardManager.Keyboard.setDarkThemeId(context, KeyboardTheme.BIN_DARK_ID)
            }
            "monet" -> KeyboardColors.applyFixedTheme(context, MonetPalette.ID)
            else -> return McpToolResult("未知皮肤家族：$family", isError = true)
        }
        colorMode?.let { SkinLibraryPrefs.setColorMode(context, it) }
        return McpToolResult(skinJson().toString())
    }

    private fun deploy(): McpToolResult {
        if (EngineDeployState.isRunning()) {
            return McpToolResult("部署进行中，未重复启动", isError = true)
        }
        FabActions.deploy(context, appScope)
        return McpToolResult(
            jsonText {
                put("started", true)
                put("note", "部署异步执行，用 get_status 看 deployRunning")
            },
        )
    }

    private fun syncUserWords(): McpToolResult {
        if (FabSyncState.isRunning()) {
            return McpToolResult("同步进行中，未重复启动", isError = true)
        }
        if (!UserDictPrefs.isConfigured()) {
            return McpToolResult("用户词同步未配置（WebDAV 未绑定）", isError = true)
        }
        FabActions.sync(
            context,
            appScope,
            sessionProvider = { session },
            onNotConfigured = {},
        )
        return McpToolResult(
            jsonText {
                put("started", true)
                put("note", "同步异步执行，用 get_status 看 syncRunning")
            },
        )
    }

    /** 词典列表 + 当前方案默认词典（与造词页同口径，不取列表第一本）。 */
    private suspend fun dictsAndDefault(): Pair<List<String>, String?>? =
        withTimeoutOrNull(ENGINE_TIMEOUT_MS) {
            runCatching {
                session.runOnReady {
                    val list = getUserDictList()
                    val (userDict, dictionary) = runCatching {
                        RimeConfig.openSchema(currentSchema().schemaId).use { config ->
                            config.getString("translator/user_dict") to
                                config.getString("translator/dictionary")
                        }
                    }.getOrDefault(null to null)
                    list to UserDictManager.defaultSelectedDict(list, userDict, dictionary)
                }
            }.getOrNull()
        }

    private suspend fun listUserDicts(): McpToolResult {
        val (dicts, default) = dictsAndDefault()
            ?: return McpToolResult("引擎未就绪，稍后再试", isError = true)
        return McpToolResult(
            jsonText {
                if (default != null) put("defaultDict", default)
                putJsonArray("dicts") { dicts.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
            },
        )
    }

    private suspend fun resolveDict(requested: String?): String? {
        val (dicts, default) = dictsAndDefault() ?: return null
        return if (requested.isNullOrBlank()) default else requested.takeIf { it in dicts }
    }

    private suspend fun searchUserWords(args: JsonObject): McpToolResult {
        val query = args.stringArg("query")?.trim().orEmpty()
        if (query.isEmpty()) return McpToolResult("缺少 query 参数", isError = true)
        val limit = (args.intArg("limit") ?: 50).coerceIn(1, 200)
        val dict = resolveDict(args.stringArg("dict"))
            ?: return McpToolResult("词典不存在或引擎未就绪", isError = true)
        val tempFile = File(context.cacheDir, "mcp-export-$dict.txt")
        try {
            val count = withTimeoutOrNull(USER_WORD_TIMEOUT_MS) {
                runCatching {
                    session.runOnReady { exportUserDictLive(dict, tempFile.absolutePath) }
                }.getOrDefault(-1)
            } ?: -1
            if (count < 0 || !tempFile.exists()) {
                return McpToolResult("导出用户词典失败", isError = true)
            }
            val matches = mutableListOf<JsonObject>()
            var totalMatches = 0
            tempFile.bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (line in lines) {
                    if (line.isBlank() || line.startsWith("#")) continue
                    val parts = line.split('\t')
                    val word = parts.getOrNull(0).orEmpty()
                    val code = parts.getOrNull(1).orEmpty()
                    if (query in word || query in code) {
                        totalMatches++
                        if (matches.size < limit) {
                            matches += buildJsonObject {
                                put("word", word)
                                put("code", code)
                                parts.getOrNull(2)?.let { put("weight", it) }
                            }
                        }
                    }
                }
            }
            return McpToolResult(
                jsonText {
                    put("dict", dict)
                    put("totalMatches", totalMatches)
                    put("returned", matches.size)
                    put("words", buildJsonArray { matches.forEach { add(it) } })
                },
            )
        } finally {
            tempFile.delete()
        }
    }

    private suspend fun addUserWord(args: JsonObject): McpToolResult {
        val word = args.stringArg("word")?.trim().orEmpty()
        val code = args.stringArg("code")?.trim().orEmpty()
        if (word.isEmpty() || code.isEmpty()) {
            return McpToolResult("word 与 code 不能为空", isError = true)
        }
        if (word.length > 64 || code.length > 128 ||
            word.any { it == '\t' || it == '\n' || it == '\r' } ||
            code.any { it == '\t' || it == '\n' || it == '\r' }
        ) {
            return McpToolResult("word/code 含非法字符或过长", isError = true)
        }
        val dict = resolveDict(args.stringArg("dict"))
            ?: return McpToolResult("词典不存在或引擎未就绪", isError = true)
        // 与造词页同一路径：临时文件＋分块合并导入，经引擎线程串行。
        val tempFile = UserDictManager.stageImportFile(
            "$word\t$code\n".byteInputStream(),
            "mcp-word-$dict.txt",
        ).getOrElse { return McpToolResult("造词临时文件失败", isError = true) }
        try {
            val count = withTimeoutOrNull(USER_WORD_TIMEOUT_MS) {
                runCatching {
                    session.runOnReady {
                        UserDictManager.importUserDictInChunks(tempFile) { chunk ->
                            importUserDictLive(dict, chunk.absolutePath)
                        }
                    }
                }.getOrDefault(-1)
            } ?: -1
            return if (count > 0) {
                McpToolResult(
                    jsonText {
                        put("added", true)
                        put("dict", dict)
                        put("word", word)
                        put("code", code)
                    },
                )
            } else {
                McpToolResult(
                    if (count == 0) "未导入：该词可能已存在" else "添加失败",
                    isError = true,
                )
            }
        } finally {
            tempFile.delete()
        }
    }

    private companion object {
        const val SESSION_NAME = "mcp"
        const val ENGINE_TIMEOUT_MS = 10_000L
        const val USER_WORD_TIMEOUT_MS = 60_000L
    }
}
