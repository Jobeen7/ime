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
 * 脚本执行超预算。超预算绝不重试、绝不静默恢复。
 *
 * 分因（配额隔离降级）：[Reason.TIME] 是本会话线程的墙钟，归因
 * 确切，宿主据此停用插件待用户重开；[Reason.HEAP]／[Reason.OOM]
 * 量的是整进程堆增长，含同进程其他线程分配，归因不确切——宿主
 * 只杀本会话、不持久停用插件，免得一次进程级误报把插件打死到
 * 用户手动重开。真进程级配额须独立进程，当前不做（见类注释）。
 */
class ScriptBudgetExceeded(val reason: Reason = Reason.TIME) : RuntimeException() {
    enum class Reason { TIME, HEAP, OOM }
}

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
 *   既有异常路径。堆超限先 GC 复核（只认活对象增长，瞬时垃圾
 *   与他线程可回收分配不误杀），且堆／OOM 超限只杀本会话、不
 *   持久停用插件（见 [ScriptBudgetExceeded] 分因）。残余：这仍
 *   不是进程级配额——他线程的活对象增长仍可能误杀本会话（代价
 *   已降为单次会话失败）、未封顶的原生入口与 OOM 本身的连带
 *   影响仍可能伤进程，真隔离须独立进程，当前不做。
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
            throw ScriptBudgetExceeded(ScriptBudgetExceeded.Reason.OOM)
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
                ['isView', 'of', 'BYTES_PER_ELEMENT'].forEach(function (k) {
                  if (k in orig) { try { Guarded[k] = orig[k]; } catch (e) { } }
                });
                if (typeof orig.from === 'function') {
                  Guarded.from = function (src) {
                    if (src && typeof src.length === 'number' &&
                        src.length * elem > maxBytes) tooLarge();
                    return orig.from.apply(orig, arguments);
                  };
                }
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

              // join／concat／fromCharCode：单次原生大拼接，入口封顶。
              var origJoin = Array.prototype.join;
              if (origJoin) {
                def(Array.prototype, 'join', function (sep) {
                  var sepLen = sep == null ? 1 : String(sep).length;
                  if (this.length > MAX_ARR ||
                      this.length * sepLen > MAX_STR) tooLarge();
                  return origJoin.apply(this, arguments);
                });
              }
              var origConcat = String.prototype.concat;
              if (origConcat) {
                def(String.prototype, 'concat', function () {
                  var total = this.length;
                  for (var i = 0; i < arguments.length; i++) {
                    total += String(arguments[i]).length;
                    if (total > MAX_STR) tooLarge();
                  }
                  return origConcat.apply(this, arguments);
                });
              }
              var origFromCharCode = String.fromCharCode;
              if (origFromCharCode) {
                def(String, 'fromCharCode', function () {
                  if (arguments.length > MAX_STR) tooLarge();
                  return origFromCharCode.apply(this, arguments);
                });
              }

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
              ['isArray', 'of'].forEach(function (k) {
                if (k in origArray) GuardedArray[k] = origArray[k];
              });
              if (typeof origArray.from === 'function') {
                GuardedArray.from = function (src) {
                  if (src && typeof src.length === 'number' &&
                      src.length > MAX_ARR) tooLarge();
                  return origArray.from.apply(origArray, arguments);
                };
              }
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
                // 堆先于时间判：堆增长已实证时归因 HEAP（只杀会话），
                // 不因同轮也超时就升级成持久停用。
                val baseline = cx.getThreadLocal(HEAP_BASELINE_KEY) as? Long
                if (baseline != null && usedHeapBytes() - baseline > MAX_HEAP_GROWTH_BYTES) {
                    // 先 GC 复核再判：基线差含未回收垃圾与他线程的
                    // 瞬时分配，直接抛会误杀无辜会话。GC 后仍超才认
                    // 活对象增长。此分支只在超 64MiB 时走，罕见。
                    System.gc()
                    if (usedHeapBytes() - baseline > MAX_HEAP_GROWTH_BYTES) {
                        throw ScriptBudgetExceeded(ScriptBudgetExceeded.Reason.HEAP)
                    }
                }
                if (System.nanoTime() > deadline) throw ScriptBudgetExceeded()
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
            // 同线程已有未退出的 Context 时 enterContext 返回同一实例，
            // 其 ClassShutter 已设、再设抛 SecurityException（真机串行
            // 工作线程复用时同病）；已是 DenyAll 就不重复设。
            runCatching { cx.setClassShutter(DenyAllClassShutter) }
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
