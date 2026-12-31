// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.lifecycle.lifecycleScope
import com.jobeen.ime.R
import com.jobeen.ime.base.util.ToastUtil
import com.jobeen.ime.engine.rime.core.RimeConfig
import com.jobeen.ime.engine.rime.daemon.RimeDaemon
import com.jobeen.ime.engine.rime.daemon.RimeSession
import com.jobeen.ime.engine.rime.data.userdict.UserDictManager
import com.jobeen.ime.ui.screen.WordCreationScreen
import com.jobeen.ime.ui.screen.WordCreationUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * 独立造词页（2026-10-29 批量第 5 项）：
 * 词语＋编码 → 走与词库页导入同一合并口径（临时文件＋分块导入，
 * 经引擎线程串行，不与查词/学词并发访问同一词库），导入后立即生效。
 * 本页自带独立引擎会话（不复用词库页会话，两页可同时在返回栈）。
 */
class WordCreationActivity : ImeActivity() {
    private val uiState = WordCreationUiState()
    private var session: RimeSession? = null
    private var loadJob: Job? = null


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadDictList()
    }

    @Composable
    override fun Content() {
        WordCreationScreen(
            state = uiState,
            onBack = { finish() },
            onSelectDict = { uiState.selectedDict = it },
            onImport = { doImport() },
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        if (!isChangingConfigurations) {
            // U-M2：与用户词库页同口径——在途作业（加载／造词导入均经本会话
            // 做原生调用）先落定再销毁会话，不与在途原生调用竞跑。
            val inFlight = lifecycleScope.coroutineContext[Job]?.children?.toList().orEmpty()
            CoroutineScope(Dispatchers.IO).launch {
                inFlight.joinAll()
                runCatching { RimeDaemon.destroySession(SESSION_NAME) }
            }
        }
        session = null
    }

    private fun loadDictList() {
        loadJob?.cancel()
        loadJob = lifecycleScope.launch(Dispatchers.IO) {
            try {
                val s = RimeDaemon.createSession(SESSION_NAME)
                session = s
                val ready = withTimeoutOrNull(60_000L) {
                    s.runOnReady { }
                    true
                }
                if (ready != true) {
                    throw IllegalStateException("Rime 启动超时")
                }
                val (dicts, selected) = s.runOnReady {
                    val list = getUserDictList()
                    // 当前词库跟当前方案走，不取列表第一本（迁移后
                    // 回滚原库并存时第一本可能是旧库，造词会真写
                    // 进旧库）。
                    val (userDict, dictionary) = runCatching {
                        RimeConfig.openSchema(currentSchema().schemaId).use { config ->
                            config.getString("translator/user_dict") to
                                config.getString("translator/dictionary")
                        }
                    }.getOrDefault(null to null)
                    list to UserDictManager.defaultSelectedDict(list, userDict, dictionary)
                }
                withContext(Dispatchers.Main) {
                    uiState.dicts = dicts
                    uiState.selectedDict = selected
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Failed to load user dict list for word creation")
                withContext(Dispatchers.Main) {
                    uiState.dicts = emptyList()
                    ToastUtil.showToast(getString(R.string.user_dict_list_failed))
                }
            }
        }
    }

    private fun doImport() {
        val word = uiState.word.trim()
        val code = uiState.code.trim()
        val dict = uiState.selectedDict ?: return
        if (word.isEmpty() || code.isEmpty()) {
            uiState.error = getString(R.string.word_creation_empty)
            return
        }
        if (word.any { it == '\t' || it == '\n' || it == '\r' } ||
            code.any { it == '\t' || it == '\n' || it == '\r' }
        ) {
            uiState.error = getString(R.string.word_creation_invalid)
            return
        }
        uiState.busy = true
        uiState.error = null
        uiState.result = null
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val s = session
                    ?: throw IllegalStateException("Rime session not established")
                val tempFile = UserDictManager.stageImportFile(
                    "$word\t$code\n".byteInputStream(),
                    "word-$dict.txt",
                ).getOrThrow()
                val count = try {
                    s.runOnReady {
                        UserDictManager.importUserDictInChunks(tempFile) { chunk ->
                            importUserDictLive(dict, chunk.absolutePath)
                        }
                    }
                } finally {
                    tempFile.delete()
                }
                withContext(Dispatchers.Main) {
                    uiState.busy = false
                    when {
                        count < 0 -> uiState.error = getString(R.string.word_creation_failed)
                        count == 0 -> uiState.error = getString(R.string.word_creation_none)
                        else -> {
                            uiState.result = getString(
                                R.string.word_creation_imported, word, code,
                            )
                            uiState.word = ""
                            uiState.code = ""
                        }
                    }
                }
            } catch (e: Exception) {
                Timber.w(e, "Word creation import failed")
                withContext(Dispatchers.Main) {
                    uiState.busy = false
                    uiState.error = getString(R.string.word_creation_failed)
                }
            }
        }
    }

    companion object {
        private const val SESSION_NAME = "word-creation"
    }
}
