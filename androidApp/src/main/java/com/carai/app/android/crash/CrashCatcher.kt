package com.carai.app.android.crash

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import com.carai.app.android.host.HostRuntime
import com.carai.app.host.AppHost
import com.tencent.kuikly.core.render.android.scheduler.KuiklyRenderCoreContextScheduler
import org.json.JSONObject
import java.io.File

/**
 * Android 崩溃捕获。只负责把现场写成文件（filesDir/crash/<时间>.json），脱敏、合并、上报都在共享层 CrashReporter。
 * - 未捕获异常：写完交还给原来的 handler（系统弹窗、Bugly 等照常工作）
 * - Kuikly 异常：进程不会退出，写完立即让共享层导入。其中页面协程（点击回调等）里的异常会走到线程的未捕获处理器，
 *   但 Kuikly 线程本身没有死，拦下来显示错误页（见 [isPageCoroutine]）
 * - ANR 与 native 信号崩溃：Android 11+ 启动时读系统的退出记录。没有做主线程看门狗：
 *   它要常驻线程，且「5 秒没响应」不等于系统判定的 ANR，误报多；代价是 Android 10 及以下没有 ANR 数据
 */
object CrashCatcher {
    private const val MAX_STACK = 20_000
    private lateinit var dir: File

    /** 在 HostRuntime.start 之前调用：共享层初始化自身的崩溃也要抓到 */
    fun install(app: Application) {
        dir = File(app.filesDir, "crash")
        markLaunch(app)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            if (isPageCoroutine(thread) && PageErrorGuard.onPageDead(e)) {
                onKuiklyException(e)
                return@setDefaultUncaughtExceptionHandler
            }
            write("android", "FATAL", e.javaClass.name, "[${thread.name}] ${e.message.orEmpty()}", e.stackTraceToString())
            previous?.uncaughtException(thread, e)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) runCatching { readExitReasons(app) }
    }

    /** 连续几次没有启动成功，由共享层的 LaunchGuard 还原或清零。必须在初始化任何 SDK 之前，否则 SDK 崩溃时数不到 */
    private fun markLaunch(app: Application) {
        runCatching {
            val file = File(app.filesDir, "launch/failures")
            file.parentFile?.mkdirs()
            val count = if (file.exists()) file.readText().trim().toIntOrNull() ?: 0 else 0
            file.writeText("${count + 1}")
        }
    }

    /** 线程真的要死时由系统调用 Thread.dispatchUncaughtException；协程框架只是借用这个处理器，返回后线程照常运行 */
    private fun isPageCoroutine(thread: Thread): Boolean =
        thread.name.startsWith(KuiklyRenderCoreContextScheduler.THREAD_NAME) && Thread.currentThread() === thread &&
            Thread.currentThread().stackTrace.none { it.methodName == "dispatchUncaughtException" }

    /** Kuikly 页面里的异常（渲染层已拦下，进程继续运行） */
    fun onKuiklyException(e: Throwable) {
        write("kuikly", "FATAL", e.javaClass.name, e.message.orEmpty(), e.stackTraceToString())
        HostRuntime.runOnMain { AppHost.call("crash.import", "{}") {} }
    }

    private fun write(source: String, kind: String, type: String, message: String, stack: String, time: Long = System.currentTimeMillis()) {
        runCatching {
            dir.mkdirs()
            val json = JSONObject()
                .put("source", source).put("kind", kind).put("type", type)
                .put("message", message).put("stack", stack.take(MAX_STACK)).put("time", time)
            File(dir, "$time-${System.nanoTime()}.json").writeText(json.toString())
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.R)
    private fun readExitReasons(app: Application) {
        val prefs = app.getSharedPreferences("crash_catcher", Context.MODE_PRIVATE)
        val seen = prefs.getLong("last_exit", 0)
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val exits = am.getHistoricalProcessExitReasons(app.packageName, 0, 5).filter { it.timestamp > seen }
        val newest = exits.maxOfOrNull { it.timestamp } ?: return
        prefs.edit().putLong("last_exit", newest).apply()
        exits.forEach { info ->
            when (info.reason) {
                ApplicationExitInfo.REASON_ANR -> {
                    val trace = info.traceInputStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    write("android", "ANR", "ANR", info.description.orEmpty(), mainThread(trace), info.timestamp)
                }
                // trace 是 protobuf 格式，这里只记录发生过；完整堆栈需要 Bugly 等 NDK 捕获
                ApplicationExitInfo.REASON_CRASH_NATIVE ->
                    write("android", "FATAL", "NativeCrash", "signal ${info.status} ${info.description.orEmpty()}", "", info.timestamp)
            }
        }
    }

    /** 完整 trace 有几百 KB，只保留主线程那一段 */
    private fun mainThread(trace: String): String {
        val start = trace.indexOf("\"main\"")
        if (start < 0) return trace.take(MAX_STACK)
        val end = trace.indexOf("\n\n", start).takeIf { it > 0 } ?: trace.length
        return trace.substring(start, end)
    }
}
