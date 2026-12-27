package com.carai.app.core.startup

import com.carai.app.core.log.Logger
import com.carai.app.core.perf.PerfMonitor
import com.carai.app.core.time.AppClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job

/**
 * 启动任务编排：按「为什么拉起、什么阶段、依赖谁」执行 [StartupTask]。
 *
 * 1. 进程创建：[start] 执行 [StartupStage.PROCESS] 的任务。这时还不知道为什么被拉起。
 * 2. 拉起进程的入口调 [launch]：只执行这个原因需要的任务，连同它们依赖的。
 * 3. 后台拉起之后用户又打开了界面，会再调一次 `launch(NORMAL)`：补上没执行过的，执行过的不重复。
 *
 * 同一阶段没有依赖关系的任务交错执行，互不等待；一个任务失败只影响依赖它的任务。只在主线程使用。
 */
class Startup(
    private val clock: AppClock,
    private val perf: PerfMonitor,
    private val guard: LaunchGuard,
    private val onError: (task: String, error: Throwable) -> Unit,
) {
    private val log = Logger("Startup")
    private val tasks = LinkedHashMap<String, StartupTask>()
    private val results = HashMap<String, CompletableDeferred<Boolean>>()
    private var scope: CoroutineScope? = null
    private var startedAt = 0L
    private val pageShown = CompletableDeferred<Unit>()
    /** 只有页面真的显示才完成；[pageShown] 等不到会超时放行 */
    private val firstPage = CompletableDeferred<Unit>()
    private val idle = Mutex()
    private var watching: Job? = null

    private val _records = MutableStateFlow<List<StartupRecord>>(emptyList())
    /** 已执行的任务，调试面板查看 */
    val records: StateFlow<List<StartupRecord>> = _records.asStateFlow()

    /** 启动成功（[LaunchGuard.healthy]）后执行，由 AppGraph 提供 */
    var onHealthy: () -> Unit = {}

    /** 等到用户同意隐私协议；由 AppGraph 提供 */
    var awaitPrivacy: suspend () -> Unit = {}

    fun register(list: List<StartupTask>) = list.forEach {
        require(it.name !in tasks) { "启动任务重名：${it.name}" }
        tasks[it.name] = it
    }

    /** 进程创建时调用一次，[scope] 不随页面取消 */
    fun start(scope: CoroutineScope) {
        this.scope = scope
        startedAt = clock.nowMillis()
        sorted(tasks.values.filter { it.stage == StartupStage.PROCESS }).forEach { begin(it, gated = false) }
    }

    fun launch(reason: LaunchReason) {
        val names = sorted(tasks.values.filter { reason in it.reasons })
            .filter { it.name !in results && (it.essential || guard.mode.value != LaunchMode.SAFE) }
        if (reason == LaunchReason.NORMAL && watching == null) observe()
        if (names.isEmpty()) return
        log.i("launch ${reason.id}: ${names.joinToString { it.name }}")
        names.forEach { begin(it, gated = reason == LaunchReason.NORMAL) }
        if (reason == LaunchReason.NORMAL) scope?.launch {
            // 第一个页面是原生页面、或页面出错时收不到首帧通知，不能一直等
            delay(PAGE_TIMEOUT_MS)
            pageShown.complete(Unit)
        }
    }

    /** 第一个页面的首帧画完，由 BasePage 调用 */
    fun onPageShown() {
        firstPage.complete(Unit)
        pageShown.complete(Unit)
    }

    /** 安全模式下用户选择恢复完整功能：补上没执行的任务 */
    fun exitSafeMode() {
        guard.exitSafeMode()
        observe()
        launch(LaunchReason.NORMAL)
    }

    /** 首页真的显示出来、又正常运行了一会儿，这次启动才算成功 */
    private fun observe() {
        guard.opened()
        watching?.cancel()
        watching = scope?.launch {
            firstPage.await()
            delay(LaunchGuard.HEALTHY_AFTER_MS)
            if (guard.healthy()) onHealthy()
        }
    }

    private fun begin(task: StartupTask, gated: Boolean) {
        val scope = scope ?: return
        if (task.name in results) return
        val result = CompletableDeferred<Boolean>()
        results[task.name] = result
        val sync = task.stage <= StartupStage.BEFORE_PAGE
        scope.launch(start = if (sync) CoroutineStart.UNDISPATCHED else CoroutineStart.DEFAULT) {
            if (gated && !sync) pageShown.await()
            val ready = task.after.all { results.getValue(it).await() }
            if (task.needsPrivacy) awaitPrivacy()
            result.complete(
                when {
                    !ready -> false.also { record(task, 0, StartupState.SKIPPED) }
                    gated && task.stage == StartupStage.IDLE -> { delay(IDLE_DELAY_MS); idle.withLock { execute(task, scope) } }
                    else -> execute(task, scope)
                },
            )
        }
    }

    private suspend fun execute(task: StartupTask, scope: CoroutineScope): Boolean {
        val from = clock.nowMillis()
        val ok = try {
            task.run(scope)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            onError(task.name, e)
            false
        }
        record(task, clock.nowMillis() - from, if (ok) StartupState.DONE else StartupState.FAILED)
        return ok
    }

    private fun record(task: StartupTask, cost: Long, state: StartupState) {
        _records.update { it + StartupRecord(task.name, task.stage, clock.nowMillis() - startedAt - cost, cost, state) }
        log.i("${task.name} $state ${cost}ms")
        if (cost >= SLOW_MS) perf.record(PerfMonitor.STARTUP_TASK, cost, mapOf("task" to task.name))
    }

    /** 带上依赖，并把被依赖的排在前面。写错时直接报错：启动时必现，不会漏到线上 */
    private fun sorted(wanted: List<StartupTask>): List<StartupTask> {
        val out = LinkedHashMap<String, StartupTask>()
        fun visit(task: StartupTask, path: List<String>) {
            if (task.name in out) return
            require(task.name !in path) { "启动任务循环依赖：${(path + task.name).joinToString(" → ")}" }
            task.after.forEach { name ->
                val dep = requireNotNull(tasks[name]) { "启动任务 ${task.name} 依赖的 $name 没有登记" }
                require(dep.stage <= task.stage) { "启动任务 ${task.name} 不能依赖更晚执行的 $name" }
                visit(dep, path + task.name)
            }
            out[task.name] = task
        }
        wanted.sortedBy { it.stage }.forEach { visit(it, emptyList()) }
        return out.values.toList()
    }

    private companion object {
        const val PAGE_TIMEOUT_MS = 8_000L
        const val IDLE_DELAY_MS = 3_000L
        /** 超过这个时间的任务才上报，正常的只在调试面板看 */
        const val SLOW_MS = 100L
    }
}
