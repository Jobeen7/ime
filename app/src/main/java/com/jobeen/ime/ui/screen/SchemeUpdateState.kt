package com.jobeen.ime.ui.screen

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jobeen.ime.ImeApplication
import com.jobeen.ime.R
import com.jobeen.ime.base.ngram.DownloadResult
import com.jobeen.ime.base.ngram.GramModelDownloader
import com.jobeen.ime.base.update.WanxiangUpdateManager
import com.jobeen.ime.engine.EngineFactory
import com.jobeen.ime.data.manager.EngineDeployState
import com.jobeen.ime.data.manager.SchemeDirs
import com.jobeen.ime.engine.rime.core.Rime
import com.jobeen.ime.engine.rime.core.RimeConfig
import com.jobeen.ime.engine.rime.data.DataManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 方案更新共享状态（v3 S2/S3）：检查／开始更新／下载语法模型／本地-远程
 * 信息的全部逻辑只活在这里一份。方案页右上角更新菜单
 * （SchemaSettingsScreen）是唯一调用方（v3 S2/S3：独立更新页已删）；
 * [rememberSchemeUpdateState] 每次返回各自持有的实例，两宿主不在
 * 同一 Activity 共存，初始化重复跑与重进旧页同口径，都是幂等重读。
 *
 * 机器与原方案页更新区同一套（WanxiangUpdateManager / GramModelDownloader
 * 的进程级状态流），只是换了落点：不再只由独立页持有，改由菜单调用。
 * 本状态逻辑与原更新页同口径（守门、结果消费标记、应用级作用域下载、
 * 更新后 reload 与复检）。
 */
class SchemeUpdateState internal constructor(
    private val appContext: Context,
    private val scope: CoroutineScope,
) {
    val updatePrefs: SharedPreferences = appContext.getSharedPreferences(
        WanxiangUpdateManager.PREFS_NAME, Context.MODE_PRIVATE,
    )

    var grammarLanguage by mutableStateOf<String?>(null)
        private set
    var grammarReady by mutableStateOf(false)
        private set
    var grammarResultSeenAtMs by mutableLongStateOf(0L)
        private set
    var grammarPending by mutableStateOf(false)
        private set

    var updateInfo by mutableStateOf<WanxiangUpdateManager.UpdateInfo?>(null)
        private set
    var updateResultSeenAtMs by mutableLongStateOf(0L)
        private set
    var checkingUpdate by mutableStateOf(false)
        private set
    var updateCheckFailed by mutableStateOf(false)
        private set
    var updatePending by mutableStateOf(false)
        private set
    var localInfo by mutableStateOf<WanxiangUpdateManager.LocalInfo?>(null)
        private set
    var currentSchemaName by mutableStateOf("")
        private set
    // 更新跟随当前方案：目标与源在初始化时按当前目录解析一次。
    var updateTarget by mutableStateOf<WanxiangUpdateManager.UpdateTarget>(
        WanxiangUpdateManager.UpdateTarget.Shared,
    )
        private set
    var updateSource by mutableStateOf<WanxiangUpdateManager.UpdateSource>(
        WanxiangUpdateManager.UpdateSource.NoSource,
    )
        private set

    fun downloadGrammar(language: String) {
        if (grammarPending || updatePending) return
        if (GramModelDownloader.isRunning.value || WanxiangUpdateManager.isRunning.value) return
        if (EngineDeployState.isRunning() || EngineDeployState.isOrphanRunning()) return
        grammarPending = true
        grammarResultSeenAtMs = System.currentTimeMillis()
        val workScope =
            (appContext as? ImeApplication)?.applicationScope ?: scope
        workScope.launch {
            try {
                if (GramModelDownloader.download(language) == DownloadResult.SUCCESS) {
                    // 部署进行中不 reload：那会把进行中的全量编译
                    // 推倒重来；在途部署编的即是刚落盘的内容。
                    if (!EngineDeployState.isRunning() && !EngineDeployState.isOrphanRunning()) {
                        EngineFactory.current()?.reload()
                    }
                }
            } finally {
                grammarPending = false
            }
        }
    }

    fun checkWanxiangUpdate() {
        if (updatePending || checkingUpdate) return
        if (WanxiangUpdateManager.isRunning.value) return
        if (EngineDeployState.isRunning() || EngineDeployState.isOrphanRunning()) return
        val wanxiangSource =
            updateSource as? WanxiangUpdateManager.UpdateSource.Wanxiang ?: return
        WanxiangUpdateManager.ensureVersionHousekeeping(appContext)
        checkingUpdate = true
        updateResultSeenAtMs = System.currentTimeMillis()
        updateCheckFailed = false
        scope.launch {
            val result = WanxiangUpdateManager.checkForUpdates(
                updatePrefs, updateTarget, wanxiangSource,
            )
            checkingUpdate = false
            result.onSuccess { info ->
                updateInfo = info
            }.onFailure {
                updateCheckFailed = true
            }
        }
    }

    fun startWanxiangUpdate(info: WanxiangUpdateManager.UpdateInfo) {
        if (updatePending || grammarPending) return
        if (WanxiangUpdateManager.isRunning.value || GramModelDownloader.isRunning.value) return
        if (EngineDeployState.isRunning() || EngineDeployState.isOrphanRunning()) return
        updatePending = true
        updateResultSeenAtMs = System.currentTimeMillis()
        updateCheckFailed = false
        val workScope =
            (appContext as? ImeApplication)?.applicationScope ?: scope
        workScope.launch {
            try {
                val result = WanxiangUpdateManager.downloadAndApply(
                    updatePrefs,
                    info,
                    appContext.cacheDir,
                )
                if (result == DownloadResult.SUCCESS) {
                    // 部署进行中不 reload：理由同 downloadGrammar；
                    // 在途部署编的即是刚换上的内容。
                    if (!EngineDeployState.isRunning() && !EngineDeployState.isOrphanRunning()) {
                        EngineFactory.current()?.reload()
                    }
                    (updateSource as? WanxiangUpdateManager.UpdateSource.Wanxiang)?.let { source ->
                        WanxiangUpdateManager.checkForUpdates(updatePrefs, updateTarget, source)
                            .onSuccess { refreshed ->
                                updateInfo = refreshed
                            }
                            .onFailure {
                                updateCheckFailed = true
                            }
                    }
                    localInfo = WanxiangUpdateManager.getLocalInfo(
                        updatePrefs, updateTarget,
                        updateSource is WanxiangUpdateManager.UpdateSource.Wanxiang,
                    )
                }
            } finally {
                updatePending = false
            }
        }
    }

    /** 旧独立页首帧做的事：版本 housekeeping＋目标/源解析＋本地信息＋语法语种探测。 */
    suspend fun initialize() {
        WanxiangUpdateManager.ensureVersionHousekeeping(appContext)
        val target = WanxiangUpdateManager.resolveUpdateTarget(appContext)
        updateTarget = target
        val detected = withContext(Dispatchers.IO) {
            runCatching {
                Rime.runOnRimeMain {
                    val currentSchema = currentSchema()
                    val language = RimeConfig.openSchema(currentSchema.schemaId).use { config ->
                        config.getString("grammar/language")?.trim()?.takeIf { it.isNotEmpty() }
                    }
                    language to currentSchema.schemaId
                }
            }.getOrNull()
        }
        grammarLanguage = detected?.first
        val schemaId = detected?.second
        val source = WanxiangUpdateManager.resolveUpdateSource(target, schemaId, schemaId)
        updateSource = source
        localInfo = WanxiangUpdateManager.getLocalInfo(
            updatePrefs, target,
            source is WanxiangUpdateManager.UpdateSource.Wanxiang,
        )
        if (schemaId != null) {
            // 变体是目录（方案包）的属性：先按当前目录内容判定；
            // Base 与 Lite 共用 wanxiang_t9 / wanxiang_english，按
            // 方案 id 派生会把 Base 目录误判为 Lite。目录判定不明
            // （内置目录无文件、合并目录多主方案并存）时回退旧口径。
            val dirVariant = WanxiangUpdateManager.variantNameOfDir(
                File(DataManager.schemeDirsRoot, SchemeDirs.currentDirName(appContext)),
            )
            currentSchemaName = dirVariant
                ?: WanxiangUpdateManager.variantNameOf(schemaId, schemaId)
                ?: schemaId
        }
        if (grammarLanguage != null) {
            grammarReady = File(DataManager.sharedDataDir, "$grammarLanguage.gram").isFile
        }
    }

    suspend fun refreshLocalInfo() {
        localInfo = WanxiangUpdateManager.getLocalInfo(
            updatePrefs, updateTarget,
            updateSource is WanxiangUpdateManager.UpdateSource.Wanxiang,
        )
    }

    fun refreshGrammarReady() {
        val language = grammarLanguage ?: return
        grammarReady = File(DataManager.sharedDataDir, "$language.gram").isFile
    }
}

/**
 * 共享更新状态的组合入口：建态＋初始化＋更新/语法下载完成后的本地信息
 * 刷新（旧独立页的两个 LaunchedEffect 搬到这里，菜单与旧页共用）。
 * 每个宿主（旧页／方案页）各持一份；两宿主不在同一 Activity 共存，
 * 初始化重复跑与重进旧页同口径，都是幂等重读。
 */
@Composable
fun rememberSchemeUpdateState(): SchemeUpdateState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember { SchemeUpdateState(context.applicationContext, scope) }
    LaunchedEffect(state) { state.initialize() }
    LaunchedEffect(state) {
        var wasUpdating = false
        launch {
            WanxiangUpdateManager.isRunning.collect { running ->
                if (wasUpdating && !running) state.refreshLocalInfo()
                wasUpdating = running
            }
        }
        launch {
            GramModelDownloader.isRunning.collect { downloading ->
                if (!downloading) state.refreshGrammarReady()
            }
        }
    }
    return state
}

@Composable
internal fun UpdateInfoRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
