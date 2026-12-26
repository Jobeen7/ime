package com.jobeen.ime.engine.manager

import android.content.Context
import com.jobeen.ime.base.marisa.Prediction
import com.jobeen.ime.base.ngram.GramDb
import com.jobeen.ime.base.ngram.UserCollocationStore
import com.jobeen.ime.base.priority.CandidateFeature
import com.jobeen.ime.base.priority.PriorityCalculator
import com.jobeen.ime.base.priority.WeightConfig
import com.jobeen.ime.base.util.TextUtil
import com.jobeen.ime.data.manager.CandidatePreferCache
import com.jobeen.ime.engine.data.EngineMessage.Candidate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.io.File

class PredictionManager internal constructor(
    private val context: Context,
    // 测试缝（P1-1 方向 A）：模型构造步。生产用默认实现（真实
    // Prediction/GramDb）；单测注入可控的假构造（可挂起、可返回标记
    // 实例），以覆盖“加载中预测／销毁中预测／销毁后不赋值”的并发时序。
    // 构造步只建实例、不碰共享字段，故注入不改变生产互斥语义。
    private val modelFactory: ModelFactory = RealModelFactory,
) {

    // 两字段在加载线程写（loadModels/destroy）、Default 线程读
    // （makePredictions/重排打分），无锁交接靠 @Volatile 保证可见性
    @Volatile
    private var prediction: Prediction? = null

    @Volatile
    private var gramDb: GramDb? = null

    /**
     * 用户搭配学习（仅打字上屏）：与通用预测模型独立的个人搭配表，
     * 懒加载；存储异常在存储层内部吞掉，不影响预测主流程。
     */
    private val collocationStoreDelegate = lazy {
        UserCollocationStore(File(context.filesDir, "user_collocations.tsv"))
    }
    val collocationStore: UserCollocationStore by collocationStoreDelegate

    /** 学一对相邻搭配（非打字上屏路径不要调用）。 */
    fun learnCollocation(prev: String, next: String) {
        collocationStore.learn(prev, next)
    }

    private val calculator = PriorityCalculator()

    // 引入 Mutex 锁，防止并发重复加载导致冲突
    private val mutex = Mutex()

    /**
     * destroy() 已调用：此后 loadModels 不得再赋值新模型（E-L5）。
     * 先于 tryLock 置位——在途 loadModels 靠收尾复检看到它。
     */
    @Volatile
    private var destroyed = false

    /**
     * 加载代次：模型加载已移出引擎 jobs 队列（见 RimeEngine
     * Finish 收尾），两次部署的加载可能并发构造；后发起的一轮
     * 代次更大，先发起的旧构造即使后完成也不许覆盖新模型，
     * 收尾时按代次复检、旧构造直接销毁。
     */
    private val loadGeneration = java.util.concurrent.atomic.AtomicLong(0)

    /** 模型构造步（P1-1 方向 A）：只建实例、不碰共享字段。 */
    internal interface ModelFactory {
        suspend fun build(modelDir: File, sharedDataDir: File, language: String?): BuiltModels
    }

    internal data class BuiltModels(val prediction: Prediction?, val gramDb: GramDb?)

    /** 生产用模型构造：原 loadModels 锁内的构造段原样搬出。 */
    internal object RealModelFactory : ModelFactory {
        override suspend fun build(
            modelDir: File,
            sharedDataDir: File,
            language: String?,
        ): BuiltModels {
            // 预测模型
            val predictGram = File(modelDir, "predict.marisa")
            val prediction = if (predictGram.isFile) {
                Prediction(predictGram).apply { load() }
            } else {
                null
            }
            val gramDb = if (!language.isNullOrEmpty()) {
                val gram = File(sharedDataDir, "$language.gram")
                if (gram.isFile) {
                    // B-S3 跨包补漏：GramDb 构造时校验损坏模型会抛
                    // IllegalArgumentException；此处接住并降级为无语法模型
                    // （gramDb 保持 null，预测继续），不让一次坏模型打断部署。
                    runCatching { GramDb(gram.absolutePath) }
                        .onFailure {
                            Timber.w(it, "corrupted gram model, continuing without it")
                        }
                        .getOrNull()
                } else {
                    null
                }
            } else {
                null
            }
            return BuiltModels(prediction, gramDb)
        }
    }

    /** 测试用：当前已赋值的预测模型（null＝未加载／已销毁）。 */
    internal fun predictionForTest(): Prediction? = prediction

    /**
     * 加载预测模型（P1-1 方向 A：锁不动，建模型移出锁）。
     *
     * 慢构造（37MB 模型 mmap＋load、GramDb 构造）在锁外执行、可挂起，
     * 查询段不再被模型加载堵住；临界区只剩字段交换＋销毁旧模型。
     * 构造失败（抛错）时字段原封不动、旧模型继续服务——优于旧实现
     * “先销毁旧模型再构造”的语义（见设计文档 N5）。
     */
    suspend fun loadModels(modelDir: File, sharedDataDir: File, language: String?) {
        if (destroyed) return
        val generation = loadGeneration.incrementAndGet()
        val built = modelFactory.build(modelDir, sharedDataDir, language)
        mutex.withLock {
            if (generation != loadGeneration.get()) {
                // 已被更新一轮加载取代：旧构造销毁、不动字段，
                // 当前模型继续服务到新构造完成。
                built.prediction?.destroy()
                return@withLock
            }
            if (destroyed) {
                // E-L5 收尾复检（新位置）：destroy() 可能在本轮构造期间
                // 置位；已销毁时旧模型与新模型一并销毁，不滞留在已销毁
                // 的引擎里。destroyLocked 也清 gramDb 字段——GramDb
                // 本身是内存映射文件、无显式释放接口，由 GC 回收映射，
                // 故“只置空”即全部可做的释放，无泄漏口可补。
                destroyLocked()
                built.prediction?.destroy()
                return@withLock
            }
            destroyLocked()
            prediction = built.prediction
            gramDb = built.gramDb
        }
    }

    fun destroy() {
        // 先置销毁标志、再抢锁（E-L5）：拿不到锁说明正有 loadModels 在跑，
        // 跳过销毁不再安全——旧注释称“旧模型即将被替换”并不成立，
        // loadModels 完成后会把新模型写回已销毁引擎的字段；标志让在途
        // loadModels 在收尾复检时自行销毁新模型。仍用 tryLock、不在
        // finalizer 线程 runBlocking 等锁。
        destroyed = true
        if (mutex.tryLock()) {
            try {
                destroyLocked()
            } finally {
                mutex.unlock()
            }
        }
    }

    // 内部私有的安全销毁方法
    private fun destroyLocked() {
        prediction?.destroy()
        prediction = null
        gramDb = null
        flushCollocations()
    }

    /**
     * 键盘收起／销毁时落盘用户搭配学习：有未写盘的学习才写，
     * 无脏数据时零开销。存储未初始化时不触发懒加载。
     */
    fun flushCollocations() {
        if (collocationStoreDelegate.isInitialized()) collocationStore.flush()
    }

    /** 用户搭配候选：按个人计数排序，排在通用模型候选之前。 */
    private fun userCandidates(lastSegment: String?): List<Candidate> {
        if (lastSegment == null) return emptyList()
        val words = collocationStore.continuations(lastSegment)
        return words.mapIndexed { index, (word, _) ->
            Candidate(
                index = index,
                text = word,
                type = Candidate.TYPE_IME_PREDICTION,
                // 与模型分同尺度比较无意义：合并时用户候选整体置前，
                // 此分只用于用户候选内部保序（已按计数降序）
                score = (words.size - index).toDouble()
            )
        }
    }

    suspend fun makePredictions(inputContext: String, lastSegment: String? = null): List<Candidate> {
        val user = userCandidates(lastSegment)
        val model = modelPredictions(inputContext)
        if (user.isEmpty()) return model
        if (model.isEmpty()) return user.take(25)
        val seen = user.mapTo(HashSet()) { it.text }
        val merged = user + model.filter { it.text !in seen }
        return merged.take(25).mapIndexed { i, c -> c.copy(index = i) }
    }

    /**
     * 偏好读口径（P0-1，与重排路径同款）：已加载走只读视图（零拷贝
     * 活表，调用方只读）；未加载走当前缓存副本（只发生在未加载的
     * 早期轮次，加载完成后全程零拷贝）。本函数不触发加载——未加载
     * 时由调用方先调 ensureLoadInBackground。
     */
    internal fun prefersView(): Map<String, Int> =
        if (CandidatePreferCache.isLoaded()) CandidatePreferCache.readOnlyView()
        else CandidatePreferCache.currentCache()

    private suspend fun modelPredictions(inputContext: String): List<Candidate> {
        val pred = prediction ?: return emptyList()
        // gramDb 只快照一次：prepareContext 与逐候选 query 必须落在
        // 同一个实例上。两处读字段之间夹着 predictNextWords 的挂起
        // 点，期间 loadModels 换模型会整体替换字段，旧实例的上下文
        // 节点位（裸 trie 下标、不带实例身份）拿到新 trie 上用，
        // valid 检查只防越界崩溃、防不住走错节点打错分。
        // 快照允许为 null：无语法模型时本就以 0 分出预测，不因此
        // 整体放弃本轮（GramDb 构造后只读、旧实例被字段弃置后由
        // 本地引用续命用完，不存在 use-after-free）
        val db = gramDb
        val possiables = TextUtil.contextSubstrings(inputContext)
        val cfg = WeightConfig()
        // 语法模型的上下文只随 inputContext 变：整轮预测算一次，
        // 逐候选复用，不再每个候选都重编码上下文并重走 trie
        val preparedCtx = db?.prepareContext(inputContext)

        for (contextStr in possiables) {
            if (contextStr.isEmpty()) continue
            // 查询段持锁：防止与 loadModels/destroy 并发导致 native use-after-free
            val words = mutex.withLock { pred.predictNextWords(contextStr) }
            if (words.isNotEmpty()) {
                // 偏好只读视图：已加载时直接读活表（P0-1，与重排路径
                // 同款，不再每轮 HashMap(cache) 全量拷贝）；未加载时
                // 不在本 job 里等加载——加载段与点击写事务同在缓存的
                // 跨挂起互斥内，首轮等它就等于等在途写事务整段。先用
                // 当前缓存（可能为空）出本轮预测，偏好在下一次按键
                // 的新批次里自然生效；同时发起后台加载，下批直接走
                // 只读视图
                if (!CandidatePreferCache.isLoaded()) {
                    CandidatePreferCache.ensureLoadInBackground(context)
                }
                val prefers = prefersView()
                val candidates = words.mapIndexed { index, it ->
                    val gramScore = preparedCtx?.let { ctx -> db?.query(ctx, it.word) } ?: 0.0
                    val preferCount = prefers[it.word] ?: 0
                    val textLen = it.word.codePointCount(0, it.word.length)
                    val score = calculator.calculate(
                        CandidateFeature(
                            frequency = preferCount.toLong(),
                            wordLength = textLen,
                            candidateCount = 1,
                            baseScore = gramScore
                        ), cfg
                    )
                    Candidate(
                        index = index,
                        text = it.word,
                        type = Candidate.TYPE_IME_PREDICTION,
                        score = score
                    )
                }.sortedByDescending { it.score }

                return candidates.take(25)
            }
        }
        return emptyList()
    }
}