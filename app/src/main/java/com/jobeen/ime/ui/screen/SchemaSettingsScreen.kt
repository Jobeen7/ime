package com.jobeen.ime.ui.screen

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.jobeen.ime.ui.theme.LocalMonetCardColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.R
import com.jobeen.ime.base.ngram.DownloadGate
import com.jobeen.ime.base.ngram.DownloadResult
import com.jobeen.ime.base.ngram.GramModelDownloader
import com.jobeen.ime.base.ngram.UpdateImportGate
import com.jobeen.ime.base.util.appScope
import com.jobeen.ime.base.update.WanxiangUpdateManager
import com.jobeen.ime.engine.rime.core.RimeConfig
import com.jobeen.ime.engine.rime.core.IRimeJob
import com.jobeen.ime.engine.rime.data.CrossProcessUserDataLock
import com.jobeen.ime.engine.rime.data.DataManager
import com.jobeen.ime.error.DeepErrorMapper
import com.jobeen.ime.data.manager.EngineDeployState
import com.jobeen.ime.data.manager.DeployAwaitResult
import com.jobeen.ime.data.manager.SchemaManager
import com.jobeen.ime.data.manager.SchemeDirs
import com.jobeen.ime.data.manager.SchemeDownload
import com.jobeen.ime.data.manager.ImportFailure
import com.jobeen.ime.data.manager.ImportOutcome
import com.jobeen.ime.data.manager.MAX_IMPORT_ZIP_BYTES
import com.jobeen.ime.data.manager.SchemePackageImport
import com.jobeen.ime.data.manager.SchemeSwitchPolicy
import com.jobeen.ime.data.manager.SchemeEnabled
import com.jobeen.ime.data.manager.discoverSchemes
import com.jobeen.ime.data.manager.effectiveEnabledIds
import com.jobeen.ime.data.manager.repairSchemeFiles
import com.jobeen.ime.base.util.ToastUtil
import com.jobeen.ime.engine.RimeEngine
import com.jobeen.ime.engine.EngineFactory
import com.jobeen.ime.engine.rime.core.SchemaItem
import com.jobeen.ime.ui.RimeActivity
import com.jobeen.ime.ui.screen.ScreenComponent.rowSubFontSize
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SchemaSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs =
        remember { context.getSharedPreferences(SchemaManager.PREFS_NAME, Context.MODE_PRIVATE) }
    val enabledSchemas = remember { mutableStateListOf<SchemaItem>() }
    val availableSchemas = remember { mutableStateListOf<SchemaItem>() }
    // 本地信息（打开页面即计算，用于"本地信息"卡片展示）
    var currentSchemaName by remember { mutableStateOf("") }
    var editMode by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    // v3 S2：方案更新菜单与旧更新页共用同一份更新状态（检查／开始更新／
    // 下载语法模型／本地-远程信息的逻辑见 SchemeUpdateState.kt，
    // 此处只读状态、不另写一套）。
    val updateState = rememberSchemeUpdateState()
    var updateDetailOpen by remember { mutableStateOf(false) }
    var currentSchemeId by remember { mutableStateOf("") }
    // 多目录模型：当前目录名（引擎 user 目录 = 根 / 此名）；目录切换、
    // 导入新目录后随之更新，管理页与启用表一律按此目录读写。
    var currentDir by remember { mutableStateOf(SchemeDirs.currentDirName(context)) }
    var dirBrowser by remember { mutableStateOf(false) }
    var dirDetail by remember { mutableStateOf<String?>(null) }
    var dirSwitching by remember { mutableStateOf(false) }
    val deployRunning by EngineDeployState.running.collectAsStateWithLifecycle()
    // 更新菜单行内实时态（检查／更新／语法下载的进行态与进度，守门
    // 口径与旧更新页一致：部署进行中时三项更新动作全禁用）。
    val updateRunning by WanxiangUpdateManager.isRunning.collectAsStateWithLifecycle()
    val updateProgress by WanxiangUpdateManager.progress.collectAsStateWithLifecycle()
    val grammarDownloading by GramModelDownloader.isRunning.collectAsStateWithLifecycle()
    val grammarResult by GramModelDownloader.lastResult.collectAsStateWithLifecycle()
    val orphanDeployRunning by EngineDeployState.orphanRunning.collectAsStateWithLifecycle()
    val updateDeployBusy = deployRunning || orphanDeployRunning
    var schemasEmpty by remember { mutableStateOf(false) }
    var manageDeploying by remember { mutableStateOf(false) }
    var manageDeployError by remember { mutableStateOf<String?>(null) }
    var versionById by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    // 每行版本缓存：loadSchemas 每轮询都重算（引擎任务 + 逐方案 openSchema）
    // 开销大；缓存键 = 当前目录 + 方案 id 序列，键不变时直接复用缓存，
    // 键变化（切目录 / 方案集变化）时失效重算。缓存随组合销毁而丢，
    // 重进页面重新计算，不会把更新后的版本长期钉在旧值上。
    var versionCacheKey by remember { mutableStateOf<String?>(null) }
    var versionCache by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var sourceById by remember {
        mutableStateOf<Map<String, SchemeSwitchPolicy.SchemeSource>>(emptyMap())
    }
    val scope = rememberCoroutineScope()
    /**
     * 更新/导入交叉忙：更新两路任一在跑，或任一事务持有交叉闸
     * （更新两路入口与导入事务共用 [UpdateImportGate] 互斥）。
     * 导入/切换/下载入口据此拒入——只查部署状态关不住更新：
     * 更新换位会撞上导入的解压/换位/失败回滚，偏好记新版而
     * 磁盘被盖回旧词库后不再有更新入口（记录优先口径）。
     */
    fun updateBusy(): Boolean =
        WanxiangUpdateManager.isRunning.value ||
            GramModelDownloader.isRunning.value ||
            DownloadGate.isBusy ||
            UpdateImportGate.isHeld
    // ---- 导入：SAF 选 zip / 下载完成 → 直接导入新目录（无确认页） ----
    // importBusy 时 Scaffold 内容切到等待页；失败只 toast，不留错误页。
    // 导入落盘目标是独立新目录（同名合并覆盖）；登记不再写入（只读
    // 旧登记用于列表来源显示）。
    // 迁移失败显示：W1 接口 migrationError 的页内镜像，重试后刷新。
    var migrationErrorText by remember {
        mutableStateOf(SchemeDirs.migrationError(context))
    }
    var importBusy by remember { mutableStateOf(false) }
    val importPrefs = remember {
        context.getSharedPreferences(SchemePackageImport.PREFS_NAME, Context.MODE_PRIVATE)
    }
    // ---- 第三期远程下载：条目列表 / 新增表单 / 下载进度 / 下载错误 ----
    // 下载条目只存方案名 + URL（SchemeDownload 偏好）；Header 每次下载时
    // 输入、不持久化，表单里的 Header 只用于紧随其后的那次下载。
    val downloadPrefs = remember {
        context.getSharedPreferences(SchemeDownload.PREFS_NAME, Context.MODE_PRIVATE)
    }
    val downloadEntries = remember { mutableStateListOf<SchemeDownload.DownloadEntry>() }
    var downloadPage by remember { mutableStateOf(false) }
    var downloadFormOpen by remember { mutableStateOf(false) }
    var downloadFormName by remember { mutableStateOf("") }
    var downloadFormUrl by remember { mutableStateOf("") }
    val downloadFormHeaders = remember { mutableStateListOf<Pair<String, String>>() }
    var downloadFormError by remember { mutableStateOf<DownloadFormError?>(null) }
    var downloadRunning by remember { mutableStateOf(false) }
    var downloadProgressBytes by remember { mutableLongStateOf(0L) }
    var downloadProgressTotal by remember { mutableLongStateOf(-1L) }
    var downloadProgressName by remember { mutableStateOf("") }
    var downloadError by remember { mutableStateOf<DownloadErrorState?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var downloadCall by remember { mutableStateOf<Call?>(null) }
    // 重试下载用：上次下载的名 / URL / Header（Header 不持久化，
    // 只活在本次组合里，重进页面后重试入口不再出现）。
    var lastDownloadName by remember { mutableStateOf("") }
    var lastDownloadUrl by remember { mutableStateOf("") }
    var lastDownloadHeaders by remember {
        mutableStateOf<List<Pair<String, String>>>(emptyList())
    }
    // URL 来源方案 id 集（登记里 source=URL 的方案，列表来源处显示 URL）。
    var urlSourceIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    // 整包下载专用 client：连接 15s / 读取 120s；callTimeout 300s
    // 封顶整条调用（含重定向）：须大于单次 read 超时口径，300 秒取整；
    // https→http 降级禁跟随。慢速涓流超过 300s 即按超时失败，不再无限拖长。
    val downloadClient = remember {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .callTimeout(300, TimeUnit.SECONDS)
            .build()
    }
    // 回调内不可用 stringResource，提前在组合阶段解析
    val msgDirSwitchFailed = stringResource(R.string.schema_dir_switch_failed)
    val msgManageDeployFailed = stringResource(R.string.schema_manage_deploy_failed)
    val msgManageDeployTimeout = stringResource(R.string.schema_deploy_timeout)
    // SAF 复制失败 toast 同口径：launch 块内 context.getString 是
    // LocalContextGetResourceValueCall（B-X-1 移行后基线脱钩报出），
    // 与上三行同法提前解析，不动基线。
    val msgImportTooLarge = stringResource(R.string.schema_import_error_too_large)
    val msgImportIo = stringResource(R.string.schema_import_error_io)
    val msgImportCopy = stringResource(R.string.schema_import_error_copy)

    // 方案列表来自磁盘发现（当前目录根＋shared 根，绝不递归），不再读引擎实时表：
    // 部署中列表不变空；导入安装 / 部署完成后重调即刷新。
    suspend fun loadSchemas() {
        val currentDirFile = DataManager.userDataDir
        val sharedDirFile = DataManager.sharedDataDir
        // 存量修复先行：导入前已落盘的旧目录可能缺 schema: 字段或
        // options: 段，修好再读表；仅写内容有变的文件，只修当前目录。
        repairSchemeFiles(currentDirFile)
        val disk = discoverSchemes(currentDirFile, sharedDirFile)
        val allItems =
            disk.map { SchemaItem(it.id, it.name, it.layout, it.punctuation, it.kind) }
        schemasEmpty = allItems.isEmpty()
        if (allItems.isNotEmpty()) {
            // 启用顺序按当前目录启用表回落链读（custom → 目录 default.yaml →
            // shared default.yaml → 磁盘全体）；custom 文件不存在时（新目录首跑）
            // 把结果写回 custom＋镜像，之后各写操作同步维护。
            val enabledIds = effectiveEnabledIds(
                currentDirFile, sharedDirFile, disk.map { it.id }
            )
            val byId = allItems.associateBy { it.id }
            val seen = mutableSetOf<String>()
            enabledSchemas.clear()
            enabledSchemas.addAll(enabledIds.mapNotNull { byId[it]?.also { seen.add(it.id) } })
            availableSchemas.clear()
            availableSchemas.addAll(allItems.filter { it.id !in seen })
            val customFile = File(currentDirFile, "default.custom.yaml")
            if (!customFile.exists()) {
                SchemeEnabled.writeEnabledCustomFile(
                    customFile, enabledSchemas.map { it.id }
                )
                SchemeEnabled.writeEnabledMirror(prefs, enabledSchemas.map { it.id })
            }
            // 将当前正在使用的方案置顶（顶部的方案即为"默认"方案）
            val currentId = withContext(Dispatchers.IO) {
                runCatching {
                    (EngineFactory.current() as? IRimeJob)?.awaitJob<String?>(null) {
                        currentSchema().schemaId
                    }
                }.getOrNull()
            }
            if (currentId != null) {
                val idx = enabledSchemas.indexOfFirst { it.id == currentId }
                if (idx > 0) {
                    val item = enabledSchemas.removeAt(idx)
                    enabledSchemas.add(0, item)
                    saveOrder(prefs, currentDir, enabledSchemas)
                }
            }
            // 「当前选择的方案」显示万象变体短名（Base/Pro/Lite/Pure），按
            // 实际方案派生，不再写死 Lite：当前方案识别不出变体（如英文方案）
            // 时在已启用列表里找第一个万象拼音方案，都没有则显示当前方案名
            val current = enabledSchemas.firstOrNull { it.id == currentId }
                ?: enabledSchemas.firstOrNull()
            val variant = current?.let {
                WanxiangUpdateManager.variantNameOf(it.id, it.name)
            } ?: enabledSchemas.firstNotNullOfOrNull {
                WanxiangUpdateManager.variantNameOf(it.id, it.name)
            }
            currentSchemaName = variant ?: current?.name ?: ""
            currentSchemeId = currentId ?: ""
            // 每行版本（schema/version；万象族显示 LTS，包版本不在
            // schema 内，不编造）与来源（user 层有方案文件即用户，
            // 否则内置；两层都没有时回落内置，见编排器注释）。
            // 版本计算走缓存（见 versionCacheKey 处注释）：轮询重调
            // loadSchemas 时键不变直接复用，不再每次都跑引擎任务。
            val versionKey = "$currentDir|${allItems.joinToString(",") { it.id }}"
            versionById = if (versionKey == versionCacheKey) {
                versionCache
            } else {
                runCatching {
                    (EngineFactory.current() as? IRimeJob)?.awaitJob(emptyMap<String, String>()) {
                        allItems.associate { item ->
                            item.id to runCatching {
                                RimeConfig.openSchema(item.id).use {
                                    it.getString("schema/version").orEmpty()
                                }
                            }.getOrDefault("")
                        }
                    } ?: emptyMap()
                }.getOrDefault(emptyMap()).also {
                    versionCacheKey = versionKey
                    versionCache = it
                }
            }
            sourceById = withContext(Dispatchers.IO) {
                allItems.associate { item ->
                    val inUser = File(DataManager.userDataDir, "${item.id}.schema.yaml").exists()
                    val inShared =
                        File(DataManager.sharedDataDir, "${item.id}.schema.yaml").exists()
                    item.id to SchemeSwitchPolicy.classifySource(inUser, inShared)
                }
            }
            // URL 来源方案 id 集（登记里 source=URL 的包所含方案，行来源处
            // 显示 URL 而非用户，与本地导入区分；登记缺失时自然为空集）。
            urlSourceIds = SchemePackageImport.decodeRegistry(
                importPrefs.getString(SchemePackageImport.KEY_PACKAGE_REGISTRY, null),
            ).records.filter { it.source == SchemePackageImport.PackageSource.URL }
                .flatMap { it.schemeIds }.toSet()
        } else {
            // 磁盘确实无方案：清掉旧列表（磁盘已知为空，不是加载中），
            // 当前方案 id 与名同步清零，不留滞留旧值（旧分支只清列表）。
            enabledSchemas.clear()
            availableSchemas.clear()
            currentSchemeId = ""
            currentSchemaName = ""
        }
    }



    // ---- 第一期方案切换：部署 / 回退（状态机见协调器） ----

    /** 把完整顺序写回偏好并同步两列（调用方只传完整顺序，不丢项）。 */
    // 进页加载：磁盘列表一次读完，不再轮询等待引擎表；
    // 部署中列表不变空，部署完由各入口重调 loadSchemas 刷新。
    LaunchedEffect(Unit) {
        migrationErrorText = SchemeDirs.migrationError(context)
        loadSchemas()
    }

    /**
     * 多目录切换：守门→读目标启用表→指针→写 custom＋镜像→deployAndAwait→选首位方案。
     * 失败＝指针＋镜像回滚＋toast（目标 custom 已写可留，下次切过去即用；
     * 不 reload 回滚部署、不自动重试）；切换期间列表保持旧目录磁盘表（不变空）。
     * @param forceReload true 时即使目标就是当前目录也走完整部署（重装后必须重编
     * 新包内容；普通切换无变化时仍早退）。
     * @return true = 已启动切换协程，false = 守门早退（未启动）。
     */
    fun switchDirectory(
        targetDir: String,
        forceReload: Boolean = false,
    ): Boolean {
        // 第二道防线：目录浏览器不得切入 build（部署产物目录，listDirs
        // 已排除、importDirName 已把 "build" 映射为 "build-pkg"）：非法
        // 输入与函数内其他守门早退同口径，静默返回 false，不置错。
        if (targetDir == "build") return false
        if (dirSwitching || (targetDir == currentDir && !forceReload)) return false
        if (EngineDeployState.isRunning()) {
            ToastUtil.showToast(context.getString(R.string.fab_deploy_busy))
            return false
        }
        if (updateBusy()) {
            ToastUtil.showToast(context.getString(R.string.schema_update_busy))
            return false
        }
        val prevDir = currentDir
        val prevOrder = enabledSchemas.map { it.id }
        dirSwitching = true
        appScope.launch {
            var succeeded = false
            var deployTimedOut = false
            try {
                val targetDirFile = File(DataManager.schemeDirsRoot, targetDir)
                val targetDisk = discoverSchemes(targetDirFile, DataManager.sharedDataDir)
                val targetEnabled = effectiveEnabledIds(
                    targetDirFile, DataManager.sharedDataDir, targetDisk.map { it.id }
                )
                if (targetDisk.isEmpty()) {
                    // 合并层（目录＋共享）皆空：无方案可部署，禁切，
                    // 指针不动；否则指针切过去、部署回落 .default、
                    // 选方案被跳过，界面滞留旧方案 id。
                    ToastUtil.showToast(context.getString(R.string.schema_dir_empty_schemes))
                    dirSwitching = false
                    return@launch
                }
                SchemeDirs.setCurrentDirName(context, targetDir)
                currentDir = targetDir
                if (targetEnabled.isNotEmpty()) {
                    SchemeEnabled.writeEnabledCustomFile(
                        File(targetDirFile, "default.custom.yaml"), targetEnabled
                    )
                }
                SchemeEnabled.writeEnabledMirror(prefs, targetEnabled)
                // 切入前修好目标目录的方案文件（与导入注入同口径），
                // 使随后部署读到的是已补段的文件；仅写内容有变的文件。
                repairSchemeFiles(targetDirFile)
                // 部署超时随目标目录体积缩放（纯函数，见
                // SchemePackageImport.deployTimeoutMs）：小目录与旧 180 秒
                // 一致，大目录放宽、上限 1800 秒。
                val dirTotalBytes = runCatching {
                    targetDirFile.walkTopDown()
                        .filter { it.isFile }.sumOf { it.length() }
                }.getOrDefault(0L)
                val deployTimeout = SchemePackageImport.deployTimeoutMs(dirTotalBytes)
                val deployed = (EngineFactory.current() as? RimeEngine)
                    ?.deployAndAwait(deployTimeout) ?: DeployAwaitResult.FAILED
                if (deployed == DeployAwaitResult.TIMEOUT_RUNNING) {
                    deployTimedOut = true
                    throw IllegalStateException("switch deploy timeout")
                }
                if (deployed != DeployAwaitResult.COMPLETED) {
                    throw IllegalStateException("switch deploy failed")
                }
                if (targetEnabled.isNotEmpty()) {
                    EngineFactory.current()?.selectSchema(targetEnabled[0])
                }
                succeeded = true
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) {
                    // U-M5：取消不是失败——不回滚、不 Toast、不 loadSchemas，
                    // 直接重抛（与管理页保存部署的 catch 同口径）；但
                    // dirSwitching 必须先复位，否则目录切换永久锁死（catch
                    // 后的复位句走不到）。指针与内存态已一致指在目标目录，
                    // 部署结果未知，不擅自回滚。
                    dirSwitching = false
                    throw e
                }
                // 失败：指针＋镜像回滚；目标 custom 已写可留，下次切过去
                // 即用；不 reload 回滚部署、不自动重试。
                runCatching {
                    SchemeDirs.setCurrentDirName(context, prevDir)
                    currentDir = prevDir
                    SchemeEnabled.writeEnabledMirror(prefs, prevOrder)
                }
                ToastUtil.showToast(
                    context.getString(
                        if (deployTimedOut) {
                            R.string.schema_deploy_timeout
                        } else {
                            R.string.schema_dir_switch_failed
                        }
                    )
                )
            }
            dirSwitching = false
            if (succeeded) {
                dirBrowser = false
                dirDetail = null
            }
            loadSchemas()
        }
        return true
    }

    // ---- 导入：SAF 选 zip / 下载完成 → 直接导入新目录（无确认页） ----
    // runImportPick（SAF 复制）与 startDownload（下载完成）共用 runImport：
    // 解压→规划→事务换位→切指针→镜像→换位后注入→部署→选首位新方案；失败只 toast。
    // 导入中 importBusy 置位（等待页 + 顶栏返回禁用），跑完落主列表刷新。
    /** 导入失败种类 → toast 文案（部署失败/超时均已回滚指针，见 runImport）。 */
    fun importFailureString(failure: ImportFailure): Int = when (failure) {
        ImportFailure.NOT_ZIP -> R.string.schema_import_error_zip
        ImportFailure.TOO_LARGE -> R.string.schema_import_error_too_large
        ImportFailure.NO_SCHEMA -> R.string.schema_import_error_no_schema
        ImportFailure.BAD_PACKAGE -> R.string.schema_import_error_invalid_package
        ImportFailure.IO_ERROR -> R.string.schema_import_error_io
        ImportFailure.DEPLOY_FAILED -> R.string.schema_import_error_install
        ImportFailure.DEPLOY_TIMEOUT -> R.string.schema_deploy_timeout
    }

    /**
     * SAF / 下载共用的导入飞行（见 SchemePackageImport.importPackageTransaction）。
     * 成功与部署失败都落到主列表并刷新（部署失败时内容已回滚、超时时内容不动，
     * 指针＋镜像均回滚到导入前，与切换失败同口径）；校验类失败只 toast，指针与列表不动。
     * 调用方负责 importBusy 的置位与复位、暂存 zip 的删除。
     */
    suspend fun runImport(zipFile: File, fallbackName: String) {
        // 交叉互斥：整个导入事务（解压/换位/部署/失败回滚）持有
        // 交叉闸，更新两路入口抢不到即 BUSY；反之更新进行中时
        // 本处抢闸失败即整单放弃——换位与回滚会删/盖目标目录，
        // 绝不能与更新换位交错。抢闸失败不置失败 toast 之外的
        // 状态：调用方的 importBusy 由其 finally 复位。
        val gateToken = UpdateImportGate.tryAcquire()
        if (gateToken == null) {
            ToastUtil.showToast(context.getString(R.string.schema_update_busy))
            return
        }
        // 跨进程文件锁（B-X-1）：与交叉闸同进同出——闸只拦本进程，
        // 文件锁拦另一进程（:ime 服务）的部署／同步；锁被占报忙、
        // 取锁异常按存储读写失败 toast（既有 IO_ERROR 文案，不新增串）。
        when (CrossProcessUserDataLock.tryAcquire(DataManager.userDataDir)) {
            CrossProcessUserDataLock.AcquireResult.BUSY -> {
                ToastUtil.showToast(context.getString(R.string.schema_update_busy))
                UpdateImportGate.release(gateToken)
                return
            }
            CrossProcessUserDataLock.AcquireResult.FAILED -> {
                ToastUtil.showToast(context.getString(R.string.schema_import_error_io))
                UpdateImportGate.release(gateToken)
                return
            }
            CrossProcessUserDataLock.AcquireResult.ACQUIRED -> Unit
        }
        try {
        // 部署失败回滚用：导入前指针与镜像（与切换失败同口径）。
        val prevDir = currentDir
        val prevOrder = enabledSchemas.map { it.id }
        val outcome = SchemePackageImport.importPackageTransaction(
            zipFile = zipFile,
            fallbackName = fallbackName,
            schemeDirsRoot = DataManager.schemeDirsRoot,
            sharedDir = DataManager.sharedDataDir,
            cacheDir = context.cacheDir,
            writeMirror = { ids -> SchemeEnabled.writeEnabledMirror(prefs, ids) },
            setCurrentDir = { dir ->
                SchemeDirs.setCurrentDirName(context, dir)
                currentDir = dir
            },
            deploy = { timeout ->
                // 事务全程已持交叉闸，内部部署必须走不持闸变体：
                // 持闸变体会把自己的事务当对方挡掉、整单 FAILED。
                (EngineFactory.current() as? RimeEngine)
                    ?.deployAndAwait(timeout, acquireUpdateImportGate = false)
                    ?: DeployAwaitResult.FAILED
            },
            selectSchema = { id ->
                EngineFactory.current()?.selectSchema(id)
            },
        )
        // 落点统一为主列表（下载交接的导入也不留下载页，与旧确认成功同口径）。
        downloadPage = false
        dirBrowser = false
        dirDetail = null
        if (outcome is ImportOutcome.Failed) {
            if (outcome.failure == ImportFailure.DEPLOY_FAILED ||
                outcome.failure == ImportFailure.DEPLOY_TIMEOUT
            ) {
                // 部署失败/超时：指针＋镜像回滚到导入前（与切换失败同口径）。
                // 注意：超时孤儿随后若完成，编的是新目录内容（作业可能已过
                // userDataDir 读点），但它不写指针与镜像，故不破坏回滚；
                // 内容回滚只在 FAILED 时由导入内做，超时绝不能内容回滚
                // （会删孤儿脚下的目录）。
                runCatching {
                    SchemeDirs.setCurrentDirName(context, prevDir)
                    currentDir = prevDir
                    SchemeEnabled.writeEnabledMirror(prefs, prevOrder)
                }
            }
            ToastUtil.showToast(context.getString(importFailureString(outcome.failure)))
        }
        loadSchemas()
        } finally {
            CrossProcessUserDataLock.release()
            UpdateImportGate.release(gateToken)
        }
    }

    /**
     * SAF 选包后的导入：有界复制到临时 zip → 直接 runImport。
     * 复制 8KB 缓冲、每次写入前累计实际字节、超 256MiB 立即中止；
     * 每循环检查取消，CancellationException 必须重抛（不得被
     * runCatching 吞成 COPY_FAILED）；先写 .part、成功关闭后 rename
     * 为固定名，finally 只删 .part（成功时它已被 rename 走），失败 /
     * 取消不留残留；暂存 zip 由外层 finally 删（runImport 内已读完）。
     * 错误区分：超限 → TOO_LARGE；空间不足（走 DeepErrorMapper 分类，
     * 见 isImportCopyNoSpace）→ IO_ERROR；其余读取失败 → COPY_FAILED；
     * 用户取消 → 不 toast。分类口径与 DeepErrorMapper 一致（"No space
     * left"／"ENOSPC"／"disk full" 等特征）；不含特征的空间不足仍可能
     * 误判为 COPY_FAILED，两者都是 toast、仅文案不同，不影响导入安全。
     */
    fun runImportPick(uri: Uri) {
        if (importBusy || EngineDeployState.isRunning() || dirSwitching || updateBusy()) return
        importBusy = true
        scope.launch {
            val tmpZip = File(context.cacheDir, IMPORT_TMP_ZIP_NAME)
            val partZip = File(context.cacheDir, "$IMPORT_TMP_ZIP_NAME.part")
            try {
                val displayName = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                if (idx >= 0) cursor.getString(idx) else null
                            } else {
                                null
                            }
                        }
                    }.getOrNull()
                } ?: "scheme-package.zip"
                try {
                    withContext(Dispatchers.IO) {
                        val input = context.contentResolver.openInputStream(uri)
                            ?: throw IllegalStateException("openInputStream null")
                        input.use { src ->
                            partZip.outputStream().use { output ->
                                val buf = ByteArray(8 * 1024)
                                var copied = 0L
                                while (true) {
                                    ensureActive()
                                    val n = src.read(buf)
                                    if (n < 0) break
                                    copied += n
                                    if (copied > MAX_IMPORT_ZIP_BYTES) {
                                        throw ZipTooLargeException()
                                    }
                                    output.write(buf, 0, n)
                                }
                            }
                        }
                    }
                    // 成功关闭后 rename 为固定名（同目录 rename，失败即复制失败）。
                    if (tmpZip.exists()) tmpZip.delete()
                    if (!partZip.renameTo(tmpZip)) {
                        throw IllegalStateException("rename part to tmp failed")
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: ZipTooLargeException) {
                    ToastUtil.showToast(msgImportTooLarge)
                    return@launch
                } catch (e: java.io.IOException) {
                    ToastUtil.showToast(
                        if (isImportCopyNoSpace(e)) msgImportIo else msgImportCopy
                    )
                    return@launch
                } catch (e: Exception) {
                    ToastUtil.showToast(msgImportCopy)
                    return@launch
                } finally {
                    // 只删 .part：成功时它已被 rename 走（删空操作），失败 /
                    // 取消时清掉半复制残留；固定名 tmpZip 由外层 finally 删
                    // （成功路径随后要拿它导入）。
                    partZip.delete()
                }
                runImport(tmpZip, SchemePackageImport.sanitizePackageName(displayName))
            } finally {
                importBusy = false
                tmpZip.delete()
            }
        }
    }
    // ---- 第三期远程下载：手动 URL → cacheDir 暂存 → 直接导入 ----
    // ---- 第三期远程下载：手动 URL → cacheDir 暂存 → 二期校验 / 安装 ----
    /** 下载条目读回（菜单打开下载页时刷新一次，之后改动即时写回）。 */
    fun loadDownloadEntries() {
        val entries = SchemeDownload.decodeDownloadEntries(
            downloadPrefs.getString(SchemeDownload.KEY_DOWNLOAD_ENTRIES, null),
        )
        downloadEntries.clear()
        downloadEntries.addAll(entries)
    }

    fun saveDownloadEntries() {
        downloadPrefs.edit {
            putString(
                SchemeDownload.KEY_DOWNLOAD_ENTRIES,
                SchemeDownload.encodeDownloadEntries(downloadEntries.toList()),
            )
        }
    }

    /** 打开下载表单：新增时空表单，行末下载时按条目预填（Header 永不预填）。 */
    fun openDownloadForm(prefill: SchemeDownload.DownloadEntry?) {
        downloadFormName = prefill?.name.orEmpty()
        downloadFormUrl = prefill?.url.orEmpty()
        downloadFormHeaders.clear()
        downloadFormHeaders.add("" to "")
        downloadFormError = null
        downloadFormOpen = true
    }

    /**
     * OkHttp 流式下载到目标文件（调用方在 IO 线程调）：声明长度超限
     * 直接拒，chunked 无长度时靠累计字节数兜底；声明长度与实际不符
     * 按不完整处理。取消由调用方以 Call.cancel() 中断读流，读流抛
     * 出的异常原样上抛、由调用方按 isActive 区分取消与网络错误。
     * 请求头内容绝不记日志（本函数无任何日志）。
     */
    fun downloadToFile(
        url: String,
        headers: List<Pair<String, String>>,
        target: File,
        onProgress: (Long, Long) -> Unit,
    ): DownloadOutcome {
        val builder = Request.Builder().url(url)
        headers.forEach { (headerName, headerValue) ->
            builder.header(headerName, headerValue)
        }
        val call = downloadClient.newCall(builder.build())
        downloadCall = call
        call.execute().use { response ->
            if (!response.isSuccessful) {
                return DownloadOutcome.Failed(
                    SchemeDownload.errorKindForHttp(response.code),
                    response.code,
                )
            }
            val body = response.body
                ?: return DownloadOutcome.Failed(
                    SchemeDownload.DownloadErrorKind.NETWORK,
                    0,
                )
            val total = body.contentLength()
            if (total > MAX_IMPORT_ZIP_BYTES) {
                return DownloadOutcome.Failed(
                    SchemeDownload.DownloadErrorKind.TOO_LARGE,
                    0,
                )
            }
            var downloaded = 0L
            var reported = 0L
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        output.write(buffer, 0, count)
                        downloaded += count
                        if (downloaded > MAX_IMPORT_ZIP_BYTES) {
                            return DownloadOutcome.Failed(
                                SchemeDownload.DownloadErrorKind.TOO_LARGE,
                                0,
                            )
                        }
                        // 进度节流：256KB 一报 + 完成时一报，IO 线程直接写
                        // 快照态（线程安全），避免每 32KB 触发一次重组。
                        if (downloaded - reported >= 256 * 1024 ||
                            (total > 0 && downloaded >= total)
                        ) {
                            onProgress(downloaded, total)
                            reported = downloaded
                        }
                    }
                    onProgress(downloaded, total)
                }
            }
            if (total > 0 && target.length() != total) {
                return DownloadOutcome.Failed(
                    SchemeDownload.DownloadErrorKind.INCOMPLETE,
                    0,
                )
            }
            return DownloadOutcome.Success
        }
    }

    /**
     * 发起下载：下载到导入流程共用的固定临时 zip（与 SAF 导入互斥，
     * 守门同口径），成功后直接走 runImport 导入新目录；失败按下载
     * 口径明示并删暂存。下载跑应用级作用域（appScope）：离开页面不
     * 再取消下载；取消仍经 cancelDownload（Call + Job 双中断），暂存
     * 残留 cacheDir 由系统清理。
     * 局限：进度与导入交接状态仍是页内快照态，重进页面看不到进行中
     * 的下载、完成交接写到已销毁的组合态即丢失（下载本身不取消、
     * 临时 zip 仍在缓存），重进需重新下载才可见结果——进程级下载
     * 状态不在本批范围，见汇报残余项。
     */
    fun startDownload(
        entryName: String,
        url: String,
        headers: List<Pair<String, String>>,
    ) {
        if (downloadRunning || importBusy || EngineDeployState.isRunning() || dirSwitching || updateBusy()) return
        downloadRunning = true
        downloadError = null
        downloadProgressBytes = 0L
        downloadProgressTotal = -1L
        downloadProgressName = entryName
        lastDownloadName = entryName
        lastDownloadUrl = url
        lastDownloadHeaders = headers
        val job = appScope.launch {
            try {
                val tmpZip = File(context.cacheDir, IMPORT_TMP_ZIP_NAME)
                val outcome = withContext(Dispatchers.IO) {
                    downloadToFile(url, headers, tmpZip) { bytes, total ->
                        downloadProgressBytes = bytes
                        downloadProgressTotal = total
                    }
                }
                when (outcome) {
                    is DownloadOutcome.Success -> {
                        importBusy = true
                        try {
                            runImport(
                                tmpZip,
                                SchemePackageImport.sanitizePackageName(entryName),
                            )
                        } finally {
                            importBusy = false
                            tmpZip.delete()
                        }
                    }
                    is DownloadOutcome.Failed -> {
                        tmpZip.delete()
                        downloadError = DownloadErrorState(outcome.kind, outcome.httpCode)
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                File(context.cacheDir, IMPORT_TMP_ZIP_NAME).delete()
                // 取消后 isActive 为 false：不报网络错。
                if (isActive) {
                    downloadError = DownloadErrorState(
                        SchemeDownload.DownloadErrorKind.NETWORK,
                        0,
                    )
                }
            } finally {
                downloadRunning = false
                downloadJob = null
                downloadCall = null
            }
        }
        downloadJob = job
    }

    /** 取消下载：中断 OkHttp 读流并取消协程，暂存由协程收尾清理。 */
    fun cancelDownload() {
        downloadCall?.cancel()
        downloadJob?.cancel()
    }

    /**
     * 表单提交：名 / URL / Header 校验通过后按名 upsert 条目（只存名 +
     * URL），随后立即用本次输入的 Header 发起下载——Header 不写偏好，
     * 本次下载用完即弃；行末再次下载时重新输入。
     */
    fun submitDownloadForm() {
        val name = downloadFormName.trim()
        if (name.isEmpty()) {
            downloadFormError = DownloadFormError.EMPTY_NAME
            return
        }
        val urlResult = SchemeDownload.validateDownloadUrl(downloadFormUrl)
        if (urlResult !is SchemeDownload.UrlValidation.Valid) {
            downloadFormError = DownloadFormError.BAD_URL
            return
        }
        val headersResult = SchemeDownload.buildHeaders(downloadFormHeaders.toList())
        if (headersResult !is SchemeDownload.HeadersResult.Ok) {
            downloadFormError = DownloadFormError.BAD_HEADER
            return
        }
        downloadFormError = null
        val entry = SchemeDownload.DownloadEntry(name, urlResult.url)
        val updated = SchemeDownload.upsertEntry(downloadEntries.toList(), entry)
        downloadEntries.clear()
        downloadEntries.addAll(updated)
        saveDownloadEntries()
        downloadFormOpen = false
        startDownload(entry.name, entry.url, headersResult.headers)
    }

    /** 删除下载条目（只删已存的名 + URL，不动已装方案与登记）。 */
    fun deleteDownloadEntry(entry: SchemeDownload.DownloadEntry) {
        downloadEntries.remove(entry)
        saveDownloadEntries()
    }


    // SAF 启动器（流程函数之后声明：本地函数不可前向引用）。
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) runImportPick(uri)
    }

    // 顶栏标题／返回／菜单随子页状态走（与旧自写 TopAppBar 同口径，
    // 标题字重改 Medium、返回图标不再 scale(0.8f)，走脚手架）。
    val inImportFlow = importBusy
    val inDownloadFlow = downloadPage || downloadFormOpen ||
        downloadRunning || downloadError != null
    SettingsPageLazyScaffold(
        title = stringResource(
            when {
                inImportFlow ->
                    if (downloadPage) R.string.schema_download
                    else R.string.schema_import
                dirBrowser -> R.string.schema_dir_switch
                inDownloadFlow -> R.string.schema_download
                else -> R.string.schema_settings
            },
        ),
        onBack = {
            if (importBusy || dirSwitching) return@SettingsPageLazyScaffold
            when {
                downloadFormOpen -> {
                    downloadFormOpen = false
                    downloadFormError = null
                }
                // 下载进行中返回即取消（尚未安装，取消安全）。
                downloadRunning -> cancelDownload()
                downloadError != null -> downloadError = null
                downloadPage -> downloadPage = false
                // 目录浏览：详情先回列表，列表再关浏览页。
                dirDetail != null -> dirDetail = null
                dirBrowser -> dirBrowser = false
                // 管理页返回即放弃草稿（保存才是提交口）。
                editMode -> editMode = false
                else -> {
                    saveOrder(prefs, currentDir, enabledSchemas)
                    onBack()
                }
            }
        },
        actions = {
            // 下载列表页右上角 ＋：新增下载条目（表单页 / 进行中 /
            // 错误页不给，防流程中途切走）。
            if (downloadPage && !importBusy &&
                !downloadFormOpen &&
                !downloadRunning && downloadError == null
            ) {
                IconButton(onClick = { openDownloadForm(null) }) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = stringResource(R.string.schema_download_add),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            } else if (inImportFlow || inDownloadFlow || dirBrowser) {
                // 导入 / 下载流程页与目录浏览页不给菜单与编辑入口，
                // 防流程中途切走状态。
            } else {
                // v3 S1：顶栏右上角圆钮（44dp 玻璃圆钮，mockup topbar_sub_menu
                // 样式；圆钮边框先行、液态玻璃 blur 由脚手架玻璃化统一给）。
                // 管理页（editMode）也给圆钮——更新菜单就长在这里。
                GlassCircleButton(onClick = { menuExpanded = true }) {
                    Icon(
                        FeatherIcons.moreVertical,
                        contentDescription = stringResource(R.string.schema_menu_more),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    // 菜单卡面＝莫奈色（2026-10-30 莫奈色轮）。
                    containerColor = LocalMonetCardColor.current,
                ) {
                    // v3 S2 方案更新菜单：头行＋常驻 3 行（检查更新／开始
                    // 更新／下载语法模型）；「查看版本详情」只在查出远程
                    // 信息后出现。检查／更新／下载点按后菜单不自动收起
                    // （进行态与结果都在菜单内实时可见），点菜单外任意处
                    // 收起；查看详情点按后关菜单、开详情对话框。
                    // 管理页（editMode）只给更新区，不给下载／导入／编辑／
                    // 目录切换（防中途切走未保存的草稿）。
                    val updateInfo = updateState.updateInfo
                    val localVersion = updateState.localInfo?.schemaVersion
                        ?.takeIf { it.isNotEmpty() } ?: "—"
                    val checkingUpdate = updateState.checkingUpdate
                    val updatePending = updateState.updatePending
                    val grammarPending = updateState.grammarPending
                    val grammarLanguage = updateState.grammarLanguage
                    val grammarReady = updateState.grammarReady
                    val shownGrammarResult = grammarResult?.takeIf {
                        it.finishedAtMs > updateState.grammarResultSeenAtMs
                    }
                    val grammarFailed = !grammarReady && !grammarDownloading &&
                        shownGrammarResult?.result == DownloadResult.FAILED
                    val updateStageText = when (updateProgress?.stage) {
                        WanxiangUpdateManager.UpdateProgress.Stage.SCHEMA_DOWNLOAD ->
                            stringResource(R.string.schema_update_downloading_schema)
                        WanxiangUpdateManager.UpdateProgress.Stage.DICTS_EXTRACT ->
                            stringResource(R.string.schema_update_extracting)
                        WanxiangUpdateManager.UpdateProgress.Stage.GRAM_DOWNLOAD ->
                            stringResource(R.string.schema_update_downloading_gram)
                        null -> ""
                    }
                    val updatePct = updateProgress?.let {
                        if (it.total > 0L) (it.downloaded * 100 / it.total).toInt() else 0
                    } ?: 0
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp)
                            .padding(top = 14.dp, bottom = 10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.schema_update_title),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = stringResource(
                                R.string.ui_scheme_update_current_version,
                                localVersion,
                            ),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = stringResource(R.string.schema_update_check),
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = when {
                                        checkingUpdate -> stringResource(
                                            R.string.schema_update_checking,
                                        )
                                        updateState.updateCheckFailed -> stringResource(
                                            R.string.schema_update_check_failed,
                                        )
                                        else -> stringResource(
                                            R.string.ui_scheme_update_check_desc,
                                        )
                                    },
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        leadingIcon = {
                            Icon(
                                FeatherIcons.rotateCw,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        enabled = updateState.updateSource is
                            WanxiangUpdateManager.UpdateSource.Wanxiang &&
                            !updatePending && !checkingUpdate &&
                            !updateRunning && !updateDeployBusy,
                        onClick = { updateState.checkWanxiangUpdate() },
                    )
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = stringResource(R.string.schema_update_start),
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = if (updateRunning) {
                                        "$updateStageText $updatePct%"
                                    } else {
                                        stringResource(R.string.ui_scheme_update_start_desc)
                                    },
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        leadingIcon = {
                            Icon(
                                FeatherIcons.download,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        enabled = updateInfo?.hasUpdate == true &&
                            !updatePending && !grammarPending &&
                            !updateRunning && !grammarDownloading && !updateDeployBusy,
                        onClick = {
                            updateInfo?.let { updateState.startWanxiangUpdate(it) }
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = stringResource(
                                        R.string.ui_scheme_update_download_grammar,
                                    ),
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = when {
                                        updateState.updateSource !is
                                            WanxiangUpdateManager.UpdateSource.Wanxiang ->
                                            stringResource(
                                                R.string.schema_grammar_model_unavailable,
                                            )
                                        grammarLanguage == null -> stringResource(
                                            R.string.schema_grammar_model_unavailable,
                                        )
                                        grammarReady -> stringResource(
                                            R.string.schema_grammar_model_ready,
                                        )
                                        grammarFailed -> stringResource(
                                            R.string.schema_grammar_model_failed,
                                        )
                                        grammarDownloading -> stringResource(
                                            R.string.schema_update_downloading_gram,
                                        )
                                        else -> stringResource(
                                            R.string.schema_grammar_model_desc,
                                        )
                                    },
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        leadingIcon = {
                            Icon(
                                FeatherIcons.book,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        enabled = updateState.updateSource is
                            WanxiangUpdateManager.UpdateSource.Wanxiang &&
                            grammarLanguage != null && !grammarReady &&
                            !grammarPending && !updatePending &&
                            !grammarDownloading && !updateRunning && !updateDeployBusy,
                        onClick = {
                            grammarLanguage?.let { updateState.downloadGrammar(it) }
                        },
                    )
                    if (updateInfo != null) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(
                                        R.string.ui_scheme_update_view_details,
                                    ),
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    FeatherIcons.info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(24.dp),
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                updateDetailOpen = true
                            },
                        )
                    }
                    if (!editMode) {
                        HorizontalDivider()
                        // 第三期新增「下载方案」：打开已保存下载条目列表。
                        // 切换 / 部署 / 导入校验 / 下载进行中禁用。
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.schema_download)) },
                            enabled = !dirSwitching && !deployRunning && !importBusy &&
                                !downloadRunning,
                            onClick = {
                                menuExpanded = false
                                loadDownloadEntries()
                                downloadPage = true
                            },
                        )
                        // 第二期新增「导入方案」：SAF 选 zip，走暂存校验流程。
                        // 切换 / 部署进行中禁用（维护期守卫与一期同口径）。
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.schema_import)) },
                            enabled = !dirSwitching && !deployRunning && !importBusy &&
                                !downloadRunning,
                            onClick = {
                                menuExpanded = false
                                // MIME 放宽到 */*：部分文件管理器给 zip
                                // 标别的类型会拦选；非 zip 由复制后的
                                // magic 校验拦（NOT_ZIP），.cskin 本身
                                // 是 zip、过 magic 后走正常校验流程。
                                importLauncher.launch(arrayOf("*/*"))
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.schema_list_edit)) },
                            onClick = {
                                menuExpanded = false
                                editMode = true
                            },
                        )
                        // 多目录新增「方案目录切换」：浏览根下各方案目录，
                        // 点“使用此文件夹”整套切换并重新部署。
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.schema_dir_switch)) },
                            enabled = !dirSwitching && !deployRunning && !importBusy &&
                                !downloadRunning,
                            onClick = {
                                menuExpanded = false
                                dirDetail = null
                                dirBrowser = true
                            },
                        )
                    }
                }
            }
        },
    ) {
        // 导入等待页：失败只 toast；导入不可取消，文案明示。
        if (importBusy) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    stringResource(R.string.schema_import_installing),
                    fontSize = rowSubFontSize,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.ui_schema_import_waiting_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (downloadFormOpen) {
            DownloadFormContent(
                name = downloadFormName,
                url = downloadFormUrl,
                headers = downloadFormHeaders,
                error = downloadFormError,
                onNameChange = { downloadFormName = it },
                onUrlChange = { downloadFormUrl = it },
                onHeaderChange = { index, value -> downloadFormHeaders[index] = value },
                onAddHeader = { downloadFormHeaders.add("" to "") },
                onRemoveHeader = { downloadFormHeaders.removeAt(it) },
                onSubmit = { submitDownloadForm() },
                onCancel = {
                    downloadFormOpen = false
                    downloadFormError = null
                },
            )
        } else if (downloadRunning) {
            DownloadProgressContent(
                name = downloadProgressName,
                bytes = downloadProgressBytes,
                total = downloadProgressTotal,
                onCancel = { cancelDownload() },
            )
        } else if (downloadError != null) {
            DownloadErrorContent(
                error = downloadError!!,
                onRetry = {
                    if (lastDownloadUrl.isNotEmpty()) {
                        downloadError = null
                        startDownload(
                            lastDownloadName,
                            lastDownloadUrl,
                            lastDownloadHeaders,
                        )
                    }
                },
                onClose = { downloadError = null },
            )
        } else if (downloadPage) {
            DownloadListContent(
                entries = downloadEntries,
                onDownload = { openDownloadForm(it) },
                onDelete = { deleteDownloadEntry(it) },
            )
        } else if (dirBrowser) {
            SchemeDirBrowserContent(
                currentDir = currentDir,
                detailDir = dirDetail,
                onOpenDetail = { dirDetail = it },
                onBackToList = { dirDetail = null },
                switching = dirSwitching,
                onUseDir = { switchDirectory(it) },
                modifier = Modifier.fillMaxSize(),
            )
        } else if (editMode) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                SchemaManageContent(
                    allItems = enabledSchemas + availableSchemas,
                    initialEnabled = enabledSchemas.toList(),
                    onOpenRime = {
                        context.startActivity(Intent(context, RimeActivity::class.java))
                    },
                    onSave = { newEnabled ->
                        val prevEnabled = enabledSchemas.toList()
                        val all = enabledSchemas + availableSchemas
                        val enabledIds = newEnabled.map { it.id }.toSet()
                        val newAvailable = all.filter { it.id !in enabledIds }
                        // 内存态同步更新（主线程、无磁盘 IO）；读盘与写盘
                        // 一律移到下面应用级协程的 IO 上下文，完成后回主线
                        // 程刷新状态（appScope 即 MainScope）。
                        enabledSchemas.clear()
                        enabledSchemas.addAll(newEnabled)
                        availableSchemas.clear()
                        availableSchemas.addAll(newAvailable)
                        manageDeploying = true
                        manageDeployError = null
                        // 保存部署跑应用级作用域：离开页面不再取消部署；
                        // 失败恢复原启用表（custom＋镜像）并明示，不 reload
                        // 回滚部署；取消同样先恢复原表再重抛。
                        appScope.launch {
                            var deployTimedOut = false
                            try {
                                val dirFile = DataManager.userDataDir
                                withContext(Dispatchers.IO) {
                                    SchemeEnabled.writeEnabledCustomFile(
                                        File(dirFile, "default.custom.yaml"),
                                        newEnabled.map { it.id },
                                    )
                                    SchemeEnabled.writeEnabledMirror(
                                        prefs, newEnabled.map { it.id }
                                    )
                                }
                                val dirTotalBytes = runCatching {
                                    dirFile.walkTopDown()
                                        .filter { it.isFile }.sumOf { it.length() }
                                }.getOrDefault(0L)
                                val deployed = (EngineFactory.current() as? RimeEngine)
                                    ?.deployAndAwait(
                                        SchemePackageImport.deployTimeoutMs(dirTotalBytes)
                                    ) ?: DeployAwaitResult.FAILED
                                if (deployed == DeployAwaitResult.TIMEOUT_RUNNING) {
                                    deployTimedOut = true
                                    throw IllegalStateException("manage deploy timeout")
                                }
                                if (deployed != DeployAwaitResult.COMPLETED) {
                                    throw IllegalStateException("manage deploy failed")
                                }
                                newEnabled.firstOrNull()?.let {
                                    EngineFactory.current()?.selectSchema(it.id)
                                }
                                manageDeploying = false
                                editMode = false
                                loadSchemas()
                            } catch (e: Exception) {
                                withContext(NonCancellable) {
                                    runCatching {
                                        withContext(Dispatchers.IO) {
                                            SchemeEnabled.writeEnabledCustomFile(
                                                File(
                                                    DataManager.userDataDir,
                                                    "default.custom.yaml",
                                                ),
                                                prevEnabled.map { it.id },
                                            )
                                            SchemeEnabled.writeEnabledMirror(
                                                prefs, prevEnabled.map { it.id }
                                            )
                                        }
                                    }
                                }
                                manageDeploying = false
                                // S6：盘上表已恢复，页内内存态必须同步回盘上顺序。
                                // 旧代码把 loadSchemas 放在取消重抛之后，保存协程被
                                // 取消时只恢复了磁盘、内存仍滞留新顺序（管理页草稿
                                // 以 enabledSchemas 为 initialEnabled 重建，也跟着滞留）。
                                // 此处先同步恢复两列（与保存时乐观更新同口径、主线程），
                                // 再重抛取消；非取消路径随后仍走 loadSchemas 从盘上
                                // 重算（含当前方案置顶），覆盖本次同步恢复。
                                val prevIds = prevEnabled.map { it.id }.toSet()
                                enabledSchemas.clear()
                                enabledSchemas.addAll(prevEnabled)
                                availableSchemas.clear()
                                availableSchemas.addAll(all.filter { it.id !in prevIds })
                                if (e is kotlinx.coroutines.CancellationException) throw e
                                manageDeployError = if (deployTimedOut) {
                                    msgManageDeployTimeout
                                } else {
                                    msgManageDeployFailed
                                }
                                appScope.launch { loadSchemas() }
                            }
                        }
                    },
                )
            }
        } else {
            // 主列表：LazyColumn＋items；已启用行逐行懒组合，
            // 首／尾行圆角拼成一张卡的视觉。
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                val migrationError = migrationErrorText
                if (migrationError != null) {
                    item {
                        SchemaErrorCard(
                            title = stringResource(R.string.schema_dir_migration_failed),
                            message = DeepErrorMapper.userMessageForMessage(
                                context, migrationError,
                            ),
                            onRetry = {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        SchemeDirs.ensureMigrated(
                                            DataManager.schemeDirsRoot,
                                            context,
                                        )
                                    }
                                    migrationErrorText = SchemeDirs.migrationError(context)
                                }
                            },
                            retryText = stringResource(R.string.schema_switch_retry),
                        )
                        Spacer(Modifier.height(20.dp))
                    }
                }
                if (schemasEmpty) {
                    item {
                        Text(
                            stringResource(R.string.schema_dir_empty_schemes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                itemsIndexed(enabledSchemas) { index, schema ->
                    val isCurrentRow = index == 0
                    val schemaCurrentText = stringResource(R.string.schema_current)
                    val shape = when {
                        enabledSchemas.size == 1 -> MaterialTheme.shapes.large
                        index == 0 -> RoundedCornerShape(
                            topStart = 16.dp, topEnd = 16.dp,
                        )
                        index == enabledSchemas.lastIndex -> RoundedCornerShape(
                            bottomStart = 16.dp, bottomEnd = 16.dp,
                        )
                        else -> RoundedCornerShape(0.dp)
                    }
                    // “当前”方案在副标题灰字处写明，不只靠首位位置。
                    val subText = when {
                        schema.name.isBlank() && isCurrentRow -> schemaCurrentText
                        schema.name.isBlank() -> null
                        isCurrentRow -> "${schema.id} · $schemaCurrentText"
                        else -> schema.id
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(LocalMonetCardColor.current, shape)
                            .semantics(mergeDescendants = true) {
                                if (isCurrentRow) {
                                    stateDescription = schemaCurrentText
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = schema.name.ifBlank { schema.id },
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (subText != null) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = subText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                item {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.schema_enabled_only_footnote),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    // 管理页保存的部署进度框：部署中不可关闭；失败时明示并可关闭
    // （顺序已自动恢复，见 onSave 回滚）。
    if (manageDeploying) {
        SettingsDialog(
            onDismissRequest = {},
            title = stringResource(R.string.schema_manage_save),
            body = {
                Column {
                    Text(
                        stringResource(R.string.schema_manage_deploying),
                        fontSize = rowSubFontSize,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            actions = emptyList(),
        )
    }
    if (manageDeployError != null) {
        SettingsConfirmDialog(
            onDismissRequest = { manageDeployError = null },
            title = stringResource(R.string.schema_manage_save),
            text = manageDeployError!!,
            confirmText = stringResource(R.string.schema_banner_close),
            onConfirm = { manageDeployError = null },
        )
    }

    // v3 S2「查看版本详情」：本地与远程对照（与旧更新页同口径，
    // 差异值标主色）；只在检查更新查出远程信息后才从菜单进得来。
    if (updateDetailOpen) {
        val info = updateState.updateInfo
        val local = updateState.localInfo
        SettingsDialog(
            onDismissRequest = { updateDetailOpen = false },
            title = stringResource(R.string.ui_scheme_update_view_details),
            body = {
                Column {
                    UpdateInfoRow(
                        label = stringResource(R.string.schema_update_current_schema),
                        value = updateState.currentSchemaName.ifEmpty { "—" },
                    )
                    UpdateInfoRow(
                        label = stringResource(R.string.schema_update_local_schema),
                        value = local?.schemaVersion?.takeIf { it.isNotEmpty() } ?: "—",
                    )
                    UpdateInfoRow(
                        label = stringResource(R.string.schema_update_local_dict),
                        value = local?.dictFingerprint?.takeIf { it.isNotEmpty() }?.let {
                            WanxiangUpdateManager.shortFingerprint(it)
                        } ?: "—",
                    )
                    if (updateState.updateSource is
                        WanxiangUpdateManager.UpdateSource.Wanxiang
                    ) {
                        UpdateInfoRow(
                            label = stringResource(R.string.schema_update_local_gram),
                            value = local?.gramFingerprint?.let {
                                WanxiangUpdateManager.shortFingerprint(it)
                            } ?: stringResource(R.string.schema_update_no_gram),
                        )
                    }
                    if (info != null) {
                        val diffColor = MaterialTheme.colorScheme.primary
                        val darkColor = MaterialTheme.colorScheme.onSurface
                        val schemaDiff = local != null &&
                            local.schemaVersion != info.schemaRemoteVersion
                        val dictDiff = info.dictRemoteFingerprint != null &&
                            local?.dictFingerprint?.isNotEmpty() == true &&
                            info.dictRemoteFingerprint != local.dictFingerprint
                        val gramDiff = info.gramRemoteFingerprint != null &&
                            local?.gramFingerprint != null &&
                            info.gramRemoteFingerprint != local.gramFingerprint
                        UpdateInfoRow(
                            label = stringResource(R.string.schema_update_remote_schema),
                            value = info.schemaRemoteVersion,
                            valueColor = if (schemaDiff) diffColor else darkColor,
                        )
                        UpdateInfoRow(
                            label = stringResource(R.string.schema_update_remote_dict),
                            value = info.dictRemoteFingerprint?.let {
                                WanxiangUpdateManager.shortFingerprint(it)
                            } ?: "—",
                            valueColor = if (dictDiff) diffColor else darkColor,
                        )
                        UpdateInfoRow(
                            label = stringResource(R.string.schema_update_remote_gram),
                            value = info.gramRemoteFingerprint?.let {
                                WanxiangUpdateManager.shortFingerprint(it)
                            } ?: "—",
                            valueColor = if (gramDiff) diffColor else darkColor,
                        )
                    }
                }
            },
            actions = listOf(
                SettingsDialogAction(
                    text = stringResource(R.string.schema_banner_close),
                    onClick = { updateDetailOpen = false },
                ),
            ),
        )
    }
}

private fun saveOrder(prefs: SharedPreferences, dir: String, schemas: List<SchemaItem>) {
    val ids = schemas.map { it.id }
    SchemeEnabled.writeEnabledCustomFile(
        File(File(DataManager.schemeDirsRoot, dir), "default.custom.yaml"),
        ids
    )
    SchemeEnabled.writeEnabledMirror(prefs, ids)
}

/** SAF 选包后复制到的临时 zip 文件名（cacheDir 下，用完即删）。 */
private const val IMPORT_TMP_ZIP_NAME = "scheme-import.zip"

/**
 * SAF 复制失败是否空间不足（WO36，纯函数可单测）：
 * 不用内联关键词匹配（"No space left"／"ENOSPC"），走
 * [DeepErrorMapper] 既有分类口径——NO_SPACE 含 "No space left"／
 * "ENOSPC"／"disk full" 等特征（见 DeepErrorMapper.classifyMessage
 * 与 S-L7），其余 IOException 仍按复制失败报。取消不进这里
 * （调用方在 IOException 之前已重抛 CancellationException）。
 */
internal fun isImportCopyNoSpace(e: java.io.IOException): Boolean =
    DeepErrorMapper.classify(e) == DeepErrorMapper.DeepErrorCode.NO_SPACE

/** 有界复制中超限的内部信号（与 IOException 分开映射为 TOO_LARGE）。 */
private class ZipTooLargeException : Exception()
