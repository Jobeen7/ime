package com.jobeen.ime.base.speech.cloud

import org.mozilla.javascript.BaseFunction
import org.mozilla.javascript.ClassShutter
import org.mozilla.javascript.Context
import org.mozilla.javascript.ContextFactory
import org.mozilla.javascript.Function
import org.mozilla.javascript.RhinoException
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 脚本执行超预算：宿主据此杀实例、记元数据日志、停用插件待用户重开。
 * 超预算绝不重试、绝不静默恢复。
 */
class ScriptBudgetExceeded : RuntimeException()

/**
 * 脚本会话被宿主取消：在途求值在下一个指令采样点中断，绝不重试。
 * 只由宿主显式调 [RhinoSession.cancel] 产生；从不由脚本自身触发，
 * 语音插件侧永不调 cancel，故语音行为与此前完全一致。
 */
class ScriptCancelled : RuntimeException()

/**
 * 已消毒的脚本错误信息：只含异常类名与行号。
 * 绝不含脚本源码、行内容、输入文本与网络体（Rhino 原始报错可能带行内容，
 * 故调用方只许记本对象，绝不直接记原始异常消息）。
 */
data class ScriptErrorInfo(val kind: String, val line: Int)

fun sanitizeScriptError(e: Throwable): ScriptErrorInfo {
    val line = (e as? RhinoException)?.lineNumber() ?: -1
    return ScriptErrorInfo(kind = e.javaClass.simpleName, line = line)
}

/**
 * 脚本引擎沙箱（Rhino 解释执行，纯 Java、无 NDK、无类生成）。
 *
 * 隔离手段（缺一不可）：
 * - 解释级执行（optimizationLevel = -1），脚本无法生成或加载类；
 * - ClassShutter 全拒：脚本按名取不到任何 Java 类；
 * - 危险顶层名删除：Packages／java／org／com／importClass 等；
 * - 桥接只以 [BaseFunction] 形态暴露：脚本能碰到的 Java 面只有宿主
 *   显式给出的函数，函数体内全部逻辑由宿主控制，绝无反射面；
 * - 每会话独立 Context 与顶层作用域，会话间、插件间无共享全局态；
 * - 每次脚本调用都带墙钟预算（见 [eval]／[callFunction] 的 budgetMs），
 *   超限抛 [ScriptBudgetExceeded]，宿主杀实例；
 * - 内存守卫（F-42893c21af）：观察器采样点查堆增长（超
 *   [MAX_HEAP_GROWTH_BYTES] 抛预算异常）；单次原生大分配观察器
 *   拦不住，故宿主预置脚本封顶批量分配入口（字符串 repeat／
 *   pad、Array 长度、ArrayBuffer／TypedArray／DataView、fill）；
 *   OutOfMemoryError 在会话边界转成 [ScriptBudgetExceeded] 交宿主
 *   既有异常路径。残余：这不是进程级配额——堆增长含同进程其他
 *   线程分配（阈值留足余量）、未封顶的原生入口（如 join 拼接
 *   已有大串）与 OOM 本身的连带影响仍可能伤进程，真隔离须独立
 *   进程，当前不做。
 * - 可取消：宿主可随时调 [RhinoSession.cancel] 中断在途求值（下一
 *   指令采样点抛 [ScriptCancelled]）；未调 cancel 的会话行为与此
 *   前完全一致（标志默认 false，观察器只多一次线程本地读）。
 *
 * 线程纪律：一个会话只活在一个线程上（引擎 Context 线程绑定）；
 * 非属主线程调用一律抛错，宿主以串行工作线程持有本会话。
 */
class RhinoSession private constructor(
    private val cx: Context,
    private val scope: Scriptable,
) : Closeable {

    private val ownerThread: Thread = Thread.currentThread()

    @Volatile
    private var closed = false

    /**
     * 取消标志：宿主从任意线程置位，解释器在下一采样点抛
     * [ScriptCancelled]。标志只进不退（会话用完即弃，不复用）。
     */
    private val cancelFlag = AtomicBoolean(false)

    /**
     * 取消在途求值（线程安全，可从非属主线程调）。在途求值在下一
     * 指令采样点（≤512 条指令）中断抛 [ScriptCancelled]；未在
     * 途时本次会话的后续求值一进解释器即取消。语音插件侧永不调
     * 本方法，故其行为不受影响。
     */
    fun cancel() {
        cancelFlag.set(true)
    }

    private fun checkThread() {
        check(Thread.currentThread() === ownerThread) {
            "RhinoSession must be used on its owner thread"
        }
    }

    /**
     * 以 budgetMs 为墙钟预算执行一段脚本（插件文件加载、仅读元数据运行
     * 均走此口）。预算内未完成即抛 [ScriptBudgetExceeded]。
     */
    fun eval(source: String, sourceName: String, budgetMs: Long) {
        checkThread()
        check(!closed) { "session closed" }
        runBudgeted(budgetMs) {
            cx.evaluateString(scope, source, sourceName, 1, null)
        }
    }

    /** 顶层作用域挂一个桥接对象（BaseFunction 形态，见类注释）。 */
    fun putBridge(name: String, obj: Scriptable) {
        checkThread()
        ScriptableObject.putProperty(scope, name, obj)
    }

    /** 取顶层函数（插件的 start／audio／onMessage／stop 等）。 */
    fun getFunction(name: String): Function? {
        checkThread()
        val value = ScriptableObject.getProperty(scope, name)
        return value as? Function
    }

    /**
     * 以 budgetMs 预算调用顶层函数；函数缺失返回 null（调用方判缺失）。
     * 取函数与调用同在一个预算内：顶层名可能是脚本定义的 getter，
     * 预算外读取会让无限循环 getter 挂死宿主线程（F-525db3e196）。
     */
    fun callFunction(name: String, args: Array<Any?>, budgetMs: Long): Any? =
        withBudget(budgetMs) {
            val fn = getFunction(name) ?: return@withBudget null
            callFunction(fn, args, budgetMs)
        }

    fun callFunction(fn: Function, args: Array<Any?>, budgetMs: Long): Any? {
        checkThread()
        check(!closed) { "session closed" }
        return runBudgeted(budgetMs) {
            fn.call(cx, scope, scope, args)
        }
    }

    /** 读宿主 register 捕获（仅读元数据运行与会话加载后均可用）。 */
    fun readRegisterArg(): Any? {
        checkThread()
        val value = ScriptableObject.getProperty(scope, REGISTER_CAPTURE_NAME)
        return if (value === Scriptable.NOT_FOUND || value === org.mozilla.javascript.Undefined.instance) {
            null
        } else {
            value
        }
    }

    /**
     * 在 budgetMs 墙钟预算内执行宿主侧代码块：块内凡触发脚本执行
     * 之处（求值、调用、读脚本对象属性触发的 getter）同受截止
     * 时刻约束。宿主读脚本对象必须走此口——预算外 getProperty
     * 会调用脚本定义的 getter，无限循环即挂死宿主线程
     * （F-525db3e196）。可重入：嵌套预算取两者较早的截止时刻，
     * 内层绝不延长外层，退出时恢复外层截止时刻。
     */
    fun <T> withBudget(budgetMs: Long, block: () -> T): T {
        checkThread()
        check(!closed) { "session closed" }
        return runBudgeted(budgetMs, block)
    }

    private fun <T> runBudgeted(budgetMs: Long, block: () -> T): T {
        val previous = cx.getThreadLocal(DEADLINE_KEY) as? Long
        val own = System.nanoTime() + budgetMs * 1_000_000L
        val deadlineNanos = if (previous != null) minOf(previous, own) else own
        cx.putThreadLocal(DEADLINE_KEY, deadlineNanos)
        // 堆增长基线只在最外层预算立一次，嵌套预算共用（观察器据此
        // 判增长）；退出最外层即清，不跨调用累积误报。
        val outermost = previous == null
        if (outermost) cx.putThreadLocal(HEAP_BASELINE_KEY, usedHeapBytes())
        try {
            return block()
        } catch (e: OutOfMemoryError) {
            // OOM 转预算异常：宿主既有 catch (Exception) 路径可停用
            // 插件，而不是让 Error 直接崩进程。转完栈已展开、脚本
            // 引用随会话丢弃，堆有机会回收；但 OOM 的连带影响
            // （其他线程分配失败）不在此保证内，见类注释残余。
            throw ScriptBudgetExceeded()
        } finally {
            if (previous != null) {
                cx.putThreadLocal(DEADLINE_KEY, previous)
            } else {
                cx.removeThreadLocal(DEADLINE_KEY)
            }
            if (outermost) runCatching { cx.removeThreadLocal(HEAP_BASELINE_KEY) }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        // Context.exit 必须在进入线程上调用；宿主保证从工作线程关闭。
        if (Thread.currentThread() === ownerThread) {
            runCatching { cx.removeThreadLocal(CANCEL_KEY) }
            runCatching { Context.exit() }
        }
    }

    companion object {
        const val REGISTER_CAPTURE_NAME = "__registerArg"

        private const val DEADLINE_KEY = "cloudVoiceDeadlineNanos"

        /** 堆增长基线的线程本地键（最外层预算立、观察器读）。 */
        private const val HEAP_BASELINE_KEY = "cloudVoiceHeapBaselineBytes"

        /**
         * 单次预算内堆增长上限：脚本正常用量（音频帧、JSON）远低
         * 于此；同进程其他线程的并发分配也计入，故阈值留足余量，
         * 只拦失控增长，不做精确配额。
         */
        const val MAX_HEAP_GROWTH_BYTES = 64L * 1024 * 1024

        /** 取消标志的线程本地键：与 [DEADLINE_KEY] 同机制（见 [RhinoSession.cancel]）。 */
        private const val CANCEL_KEY = "cloudVoiceCancelFlag"

        /** 指令观察粒度：解释器每执行这么多指令查一次墙钟与堆增长（粒度细，堆超限少 overshoot）。 */
        private const val OBSERVER_THRESHOLD = 512

        /** 宿主 register 捕获代码：插件顶层调用 register 即被捕获，绝不执行插件逻辑。 */
        private const val REGISTER_SETUP =
            "var $REGISTER_CAPTURE_NAME = null;\n" +
                "function register(arg) { $REGISTER_CAPTURE_NAME = arg; }\n"

        /**
         * 批量分配封顶（宿主预置、插件源码前执行）：单次原生大分配
         * 不经指令观察器，只能在入口封顶。封顶函数以不可写／不可
         * 配置属性安装，脚本改不回原入口；原构造器只在闭包里。
         * 上限按语音插件正常用量留足余量（音频帧／JSON 远小于此）。
         */
        private val ALLOCATION_GUARD_SETUP = """
            (function (global) {
              var MAX_STR = 16 * 1024 * 1024;
              var MAX_BUF = 32 * 1024 * 1024;
              var MAX_ARR = 4 * 1024 * 1024;
              function def(obj, name, value) {
                try {
                  Object.defineProperty(obj, name, {
                    value: value, writable: false, configurable: false
                  });
                } catch (e) { }
              }
              function tooLarge() { throw new RangeError('allocation too large'); }

              var origRepeat = String.prototype.repeat;
              def(String.prototype, 'repeat', function (n) {
                var count = Math.floor(n) || 0;
                if (count > 0 && this.length * count > MAX_STR) tooLarge();
                return origRepeat.call(this, n);
              });
              ['padStart', 'padEnd'].forEach(function (name) {
                var orig = String.prototype[name];
                if (!orig) return;
                def(String.prototype, name, function (target) {
                  if (target > MAX_STR) tooLarge();
                  return orig.apply(this, arguments);
                });
              });

              var origFill = Array.prototype.fill;
              if (origFill) {
                def(Array.prototype, 'fill', function () {
                  if (this.length > MAX_ARR) tooLarge();
                  return origFill.apply(this, arguments);
                });
              }

              function wrapConstructor(name, maxBytes) {
                var orig = global[name];
                if (typeof orig !== 'function') return;
                var elem = orig.BYTES_PER_ELEMENT || 1;
                function Guarded() {
                  var a0 = arguments[0];
                  if (typeof a0 === 'number' && a0 * elem > maxBytes) tooLarge();
                  if (a0 && typeof a0 === 'object') {
                    if (typeof a0.byteLength === 'number' && a0.byteLength > maxBytes) tooLarge();
                    if (typeof a0.length === 'number' && a0.length * elem > maxBytes) tooLarge();
                  }
                  if (typeof Reflect !== 'undefined' && Reflect.construct) {
                    return Reflect.construct(orig, arguments);
                  }
                  return new (Function.prototype.bind.apply(
                    orig, [null].concat(Array.prototype.slice.call(arguments))))();
                }
                Guarded.prototype = orig.prototype;
                ['isView', 'from', 'of', 'BYTES_PER_ELEMENT'].forEach(function (k) {
                  if (k in orig) { try { Guarded[k] = orig[k]; } catch (e) { } }
                });
                def(global, name, Guarded);
                // 实例 .constructor 须指回封顶版，免得经实例取回原构造器绕过。
                def(orig.prototype, 'constructor', Guarded);
              }
              wrapConstructor('ArrayBuffer', MAX_BUF);
              wrapConstructor('DataView', MAX_BUF);
              ['Int8Array', 'Uint8Array', 'Uint8ClampedArray', 'Int16Array',
               'Uint16Array', 'Int32Array', 'Uint32Array', 'Float32Array',
               'Float64Array'].forEach(function (name) {
                wrapConstructor(name, MAX_BUF);
              });

              var origArray = global.Array;
              function GuardedArray() {
                if (arguments.length === 1 && typeof arguments[0] === 'number' &&
                    arguments[0] > MAX_ARR) tooLarge();
                // 必须 Reflect.construct：apply 造出的稀疏数组在
                // Rhino 下 join/toString 抛 TypeError（元素哨兵
                // 未按空位处理），真机构造才与原 Array 一致。
                if (typeof Reflect !== 'undefined' && Reflect.construct) {
                  return Reflect.construct(origArray, arguments);
                }
                return origArray.apply(null, arguments);
              }
              GuardedArray.prototype = origArray.prototype;
              ['isArray', 'from', 'of'].forEach(function (k) {
                if (k in origArray) GuardedArray[k] = origArray[k];
              });
              def(global, 'Array', GuardedArray);
              def(origArray.prototype, 'constructor', GuardedArray);
            })(this);
        """.trimIndent()

        /** 必须从顶层作用域删除的名字（ClassShutter 是第二道防线）。 */
        private val DELETED_GLOBALS = arrayOf(
            "Packages", "java", "org", "com", "javax", "edu", "net",
            "JavaAdapter", "JavaImporter", "importClass", "importPackage",
        )

        private val factoryInstalled = AtomicBoolean(false)

        private val factory = object : ContextFactory() {
            override fun makeContext(): Context {
                val cx = super.makeContext()
                cx.instructionObserverThreshold = OBSERVER_THRESHOLD
                return cx
            }

            override fun observeInstructionCount(cx: Context, instructionCount: Int) {
                // 取消优先于预算：取消是宿主的显式意图；未调 cancel
                // 时标志恒 false，本分支恒不触发，语音侧行为不变。
                if ((cx.getThreadLocal(CANCEL_KEY) as? AtomicBoolean)?.get() == true) {
                    throw ScriptCancelled()
                }
                val deadline = cx.getThreadLocal(DEADLINE_KEY) as? Long ?: return
                if (System.nanoTime() > deadline) throw ScriptBudgetExceeded()
                val baseline = cx.getThreadLocal(HEAP_BASELINE_KEY) as? Long ?: return
                if (usedHeapBytes() - baseline > MAX_HEAP_GROWTH_BYTES) {
                    throw ScriptBudgetExceeded()
                }
            }
        }

        /** 当前已用堆（total-free，含未回收垃圾，粗粒度够守卫用）。 */
        private fun usedHeapBytes(): Long {
            val runtime = Runtime.getRuntime()
            return runtime.totalMemory() - runtime.freeMemory()
        }

        /** 在当前线程新建会话（调用线程即属主线程，宿主须以串行工作线程持有）。 */
        fun create(): RhinoSession {
            if (factoryInstalled.compareAndSet(false, true)) {
                ContextFactory.initGlobal(factory)
            }
            val cx = factory.enterContext()
            cx.optimizationLevel = -1
            cx.languageVersion = Context.VERSION_ES6
            cx.setClassShutter(DenyAllClassShutter)
            val scope = cx.initStandardObjects()
            for (name in DELETED_GLOBALS) {
                scope.delete(name)
            }
            val session = RhinoSession(cx, scope)
            // 取消标志进线程本地：观察器（同一属主线程）每 512 条
            // 指令读它；置位由宿主从任意线程经 AtomicBoolean 完成。
            cx.putThreadLocal(CANCEL_KEY, session.cancelFlag)
            // register 捕获与分配封顶是宿主代码，先于插件源码执行。
            session.eval(REGISTER_SETUP, "host-register", 500L)
            session.eval(ALLOCATION_GUARD_SETUP, "host-allocation-guard", 500L)
            return session
        }

        private object DenyAllClassShutter : ClassShutter {
            override fun visibleToScripts(className: String): Boolean = false
        }
    }
}

/** 以 Kotlin lambda 包装的桥接函数：脚本调用它只进这段宿主逻辑，别无他途。 */
class BridgeFunction(
    private val fn: (args: Array<Any?>) -> Any?,
) : BaseFunction() {
    override fun call(
        cx: Context,
        scope: Scriptable,
        thisObj: Scriptable,
        args: Array<Any?>,
    ): Any? = fn(args)
}
