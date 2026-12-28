package com.carai.app.android.preview

import com.tencent.kuikly.core.manager.BridgeManager
import com.tencent.kuikly.core.manager.IBridgeCallObserver
import com.tencent.kuikly.core.manager.PagerManager
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * 统计一段操作里每一帧共享层发给原生的指令数、Kuikly 线程 CPU 时间。
 * 指令数与机器无关、每次结果基本一致，是优化前后对比的主要依据；耗时在 JVM 上只能看相对大小。
 */
@Suppress("DEPRECATION")
internal class FrameMeter(private val label: String) : IBridgeCallObserver {
    private val counts = ConcurrentHashMap<String, AtomicInteger>()
    private val frameCalls = AtomicInteger()
    private val calls = ArrayList<Int>()
    private val cpu = ArrayList<Long>()
    private val main = ArrayList<Long>()
    // android.jar 里没有 java.lang.management，运行时 JVM 有
    private val threads = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
    private val cpuTime = Class.forName("java.lang.management.ThreadMXBean").getMethod("getThreadCpuTime", Long::class.javaPrimitiveType)
    private val pageId = BridgeManager.currentPageId
    @Volatile private var thread = 0L
    private var lastCpu = 0L

    init { BridgeManager.addCallObserver(this) }

    override fun onCallKotlin(methodId: Int, vararg args: Any?) = Unit

    override fun onCallNative(methodId: Int, vararg args: Any?) {
        thread = Thread.currentThread().id
        frameCalls.incrementAndGet()
        val name = when (methodId) {
            1 -> "create ${args[2]}"
            2 -> "remove"
            3 -> "insert"
            4 -> "prop ${view(args[1])}.${args[2]}"
            5 -> "frame ${view(args[1])}"
            6 -> "measure"
            7 -> "call ${view(args[1])}.${args[2]}"
            8 -> "module ${args[1]}.${args[2]}"
            in 9..12, 14 -> "text $methodId"
            else -> "other $methodId"
        }
        counts.getOrPut(name) { AtomicInteger() }.incrementAndGet()
    }

    private fun view(tag: Any?): String = runCatching { PagerManager.getPager(pageId).getViewWithNativeRef(tag as Int)?.viewName() }.getOrNull() ?: "?"

    fun endFrame(mainNanos: Long) {
        calls += frameCalls.getAndSet(0)
        main += mainNanos / 1000
        val now = if (thread == 0L) 0L else cpuTime.invoke(threads, thread) as Long
        cpu += if (lastCpu == 0L) 0L else (now - lastCpu) / 1000
        lastCpu = now
    }

    fun count(name: String): Int = counts[name]?.get() ?: 0

    fun report() {
        BridgeManager.currentPageId = pageId
        BridgeManager.removeCallObserver()
        val busy = calls.count { it > 0 }
        println("PREVIEW PERF [$label] 帧 ${calls.size}（有指令 $busy） 指令 共 ${calls.sum()} 峰值 ${calls.maxOrNull()} | Kuikly线程 us ${stat(cpu)} | 主线程 us ${stat(main)}")
        // 第 1 帧是开始计数前没做完的页面打开工作，落不落在这里看机器快慢，和滚动无关
        val rest = calls.drop(1)
        println("PREVIEW PERF [$label] 第 1 帧 ${calls.firstOrNull()} 之后 共 ${rest.sum()} 峰值 ${rest.maxOrNull()}")
        val rt = Runtime.getRuntime()
        System.gc()
        println("PREVIEW PERF [$label] 内存 ${(rt.totalMemory() - rt.freeMemory()) shr 20} MB")
        println("PREVIEW PERF [$label] 逐帧 ${calls.joinToString(" ")}")
        counts.entries.sortedByDescending { it.value.get() }.take(14).forEach { println("PREVIEW PERF [$label]   ${it.value.get().toString().padStart(6)}  ${it.key}") }
    }

    private fun stat(v: List<Long>): String = v.sorted().let { s -> if (s.isEmpty()) "-" else "中位 ${s[s.size / 2]} P90 ${s[s.size * 9 / 10]} 最大 ${s.last()}" }
}
