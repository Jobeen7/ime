package com.jobeen.ime.data

import com.jobeen.ime.base.util.appScope
import com.jobeen.ime.data.keyboard.theme.KeyboardTheme
import com.jobeen.ime.data.keyboard.theme.KeyboardThemePresets
import com.jobeen.ime.data.theme.ReadableTheme
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import timber.log.Timber

object ThemeStore {
    private const val THEMES_FILE = "themes.json"
    const val MAX_CUSTOM_THEMES = 2

    /** 状态串行锁：import/overwrite 的读-改-写与 refresh 的回填互斥。 */
    private val stateLock = Any()

    /** 写入代次：refresh 读盘前记、回填前复核，旧读不覆盖新写。 */
    private val writeGeneration = java.util.concurrent.atomic.AtomicLong(0)

    // themes.json 使用可读的关键字（长 key）与 #AARRGGBB 十六进制颜色，美化排版。
    // 只认这一种现行格式：两代旧格式（长 key+Int 颜色、紧凑短 key）的
    // 三级 fallback 兼容已于清点 S23 拆除——themes.json 只由本 App 自
    // 写，旧格式文件按解析失败处理（保留上一个可用状态，不落盘覆盖）。
    private val readableJson = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    fun refresh() {
        val generation = writeGeneration.get()
        val file = File(App.themesDir, THEMES_FILE)
        if (!file.isFile) {
            synchronized(stateLock) {
                if (writeGeneration.get() == generation) {
                    KeyboardThemePresets.setCustomThemes(emptyList())
                }
            }
            return
        }
        val themes = runCatching { file.readText() }.getOrNull()?.let { text ->
            runCatching {
                readableJson.decodeFromString<List<ReadableTheme>>(text)
                    .map { it.toKeyboardTheme() }
            }.getOrNull()
        }
        if (themes == null) {
            // 解析失败（文件损坏/格式不符/读失败）：保留上一个可用状态，
            // 内存不清空、磁盘不覆盖，等下一次 refresh 或保存自然收敛；
            // 旧实现落到 emptyList 会把内存态清零、与磁盘内容不一致
            Timber.w("ThemeStore: failed to parse %s; keeping previous custom themes", THEMES_FILE)
            return
        }
        synchronized(stateLock) {
            if (writeGeneration.get() == generation) {
                KeyboardThemePresets.setCustomThemes(themes.take(MAX_CUSTOM_THEMES))
            }
        }
    }

    /**
     * 直接导入主题。
     * 相同 id 的主题会被原位替换；槽位未满（含已有同 id 替换）时返回 true。
     */
    fun import(theme: KeyboardTheme): Boolean = synchronized(stateLock) {
        val current = KeyboardThemePresets.customThemes.toMutableList()
        val existingIndex = current.indexOfFirst { it.id == theme.id }
        when {
            existingIndex >= 0 -> current[existingIndex] = theme
            current.size < MAX_CUSTOM_THEMES -> current.add(theme)
            else -> return false
        }
        applyCustomThemes(current)
        true
    }

    /** 覆盖指定槽位的用户主题。 */
    fun overwrite(index: Int, theme: KeyboardTheme) {
        synchronized(stateLock) {
            val current = KeyboardThemePresets.customThemes.toMutableList()
            when {
                index in current.indices -> current[index] = theme
                // 槽位未满才追加；已满且下标越界不超槽写入。
                current.size < MAX_CUSTOM_THEMES -> current.add(theme)
                else -> return
            }
            applyCustomThemes(current)
        }
    }

    /** 落盘串行：写 tmp 与 rename 在同一把锁内整体执行，防并发写交错 */
    private val writeMutex = Mutex()

    /**
     * 落盘单线程通道（D-M9）：保存是用户节奏的低频操作，但两次快速
     * 保存仍须按调用顺序落盘。旧实现在 Dispatchers.IO 多线程池上
     * launch，只靠 writeMutex 串行临界区——launch 的执行顺序本身
     * 不保证，后保存的协程可先跑、旧快照后写覆盖新主题。单线程
     * 通道保证 FIFO：先 launch 的先写完。
     */
    private val writeDispatcher = Dispatchers.IO.limitedParallelism(1)

    private fun applyCustomThemes(themes: List<KeyboardTheme>) {
        writeGeneration.incrementAndGet()
        val capped = themes.take(MAX_CUSTOM_THEMES)
        KeyboardThemePresets.setCustomThemes(capped)
        // 落盘快照与内存同口径截断，不写超槽主题。
        val snapshot = capped.map { ReadableTheme.from(it) }
        // 文件写放 IO 线程，避免阻塞主线程
        appScope.launch(writeDispatcher) {
            val file = File(App.themesDir, THEMES_FILE)
            try {
                // 原子写：锁内先写临时文件再 rename，进程在写一半时被杀
                // 不会留下截断的 themes.json（writeText 直写会丢全部自
                // 定义主题）；原「写入序号＋比序号作废旧快照」装置已于
                // 清点 S23 一并拆除——保存是用户节奏的低频操作，锁串行
                // 后完成顺序即调用顺序，不存在旧覆盖新的窗口
                writeMutex.withLock {
                    val tmp = File(App.themesDir, "$THEMES_FILE.tmp")
                    tmp.writeText(readableJson.encodeToString(snapshot))
                    check(tmp.renameTo(file)) { "rename themes file failed" }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 落盘失败不得静默吞掉（D-M9）：旧实现 runCatching 全吞，
                // 内存以为新主题已保存、磁盘仍是旧主题，下次启动悄悄
                // 回到旧主题。大声记日志，并把内存从磁盘重读回来——
                // 磁盘仍是旧内容，内存与磁盘重新一致。
                Timber.e(e, "ThemeStore: failed to persist custom themes")
                refresh()
            }
        }
    }
}