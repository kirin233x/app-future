package com.carai.app.core.crash

import com.carai.app.core.json.AppJson
import com.carai.app.core.json.decodeOrNull
import com.carai.app.core.log.Logger
import com.carai.app.core.mask.Masker
import com.carai.app.core.storage.FileSystem
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.Paths
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.time.AppClock
import com.carai.app.core.util.Ids
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException

/** 上报通道（SPI）：自建接口用 [HttpCrashUploader]，也可以换成别的 */
interface CrashUploader {
    /** 成功返回 true；失败的记录留在本地，下次再报 */
    suspend fun upload(records: List<CrashRecord>): Boolean
}

/**
 * 原生 SDK 出口（SPI）：Bugly / Sentry 已经自己捕获原生崩溃，这里只把共享层捕获的问题和用户信息转给它。
 * 三端实现见 KRTrackerModule 的 CrashAdapter。
 */
interface CrashSink {
    fun report(record: CrashRecord)
    fun setUserId(hashedUserId: String?) {}
}

/**
 * 崩溃监控门面（`core.crash`）。
 *
 * - 自动：协程异常（[handler]）、Kuikly 页面异常、原生未捕获异常（原生写文件，[importNative] 读入）
 * - 手动：`core.crash.report(e, "解析配置失败")`
 * - 面包屑：页面、点击、请求、警告日志自动记录，也可以 [breadcrumb]
 *
 * 所有内容先脱敏、落盘，**用户同意隐私协议（[uploadEnabled]）之前只存在本地**。
 * 任何方法都不会抛异常：崩溃监控自身的问题不能影响业务。
 */
class CrashReporter(
    private val kv: KeyValueStore,
    private val files: FileSystem,
    private val clock: AppClock,
    private val sink: CrashSink? = null,
    private val baseContext: () -> Map<String, String> = { emptyMap() },
) {
    private val log = Logger("Crash")
    private val uploading = Mutex()
    private val signal = Channel<Unit>(Channel.CONFLATED)

    private val _records = MutableStateFlow(kv.getObject<List<CrashRecord>>(KEY_RECORDS).orEmpty())
    /** 本地记录，最新的在最前（调试面板用） */
    val records: StateFlow<List<CrashRecord>> = _records.asStateFlow()

    // 上次运行留下的轨迹：原生崩溃在下次启动才导入，那时要配上崩溃前的操作
    private val lastTrail: List<Breadcrumb> = kv.getObject<List<Breadcrumb>>(KEY_TRAIL).orEmpty()
    private val lastContext: Map<String, String> = kv.getObject<Map<String, String>>(KEY_CONTEXT).orEmpty()

    @Volatile private var trail: List<Breadcrumb> = emptyList()
    @Volatile private var context: Map<String, String> = emptyMap()
    @Volatile private var savedAt = 0L
    private var sessionReports = 0
    private val startedAt = clock.nowMillis()

    var uploader: CrashUploader? = null

    /** 本次运行发生了致命问题、进程还在（页面已经不能用） */
    var onFatal: () -> Unit = {}

    /** 是否允许把数据发出设备（隐私协议已同意） */
    var uploadEnabled: Boolean = false
        set(value) {
            field = value
            if (value) signal.trySend(Unit)
        }

    /** 协程异常处理器：加到长期作用域里，异常会被上报而不是让进程退出 */
    fun handler(where: String): CoroutineExceptionHandler = CoroutineExceptionHandler { _, e ->
        capture(CrashKind.NON_FATAL, "coroutine", e, where)
    }

    /** 手动上报已捕获的异常。[note] 说明当时在做什么，不要放用户输入 */
    fun report(error: Throwable, note: String = "") = capture(CrashKind.NON_FATAL, "manual", error, note)

    fun breadcrumb(type: String, message: String) = guard {
        val now = clock.nowMillis()
        trail = (trail + Breadcrumb(now, type, Masker.maskText(message).take(MAX_CRUMB_CHARS))).takeLast(MAX_CRUMBS)
        // 换页必存；其余限频，避免滚动曝光、并发请求时频繁写盘
        if (type == TYPE_PAGE || now - savedAt >= SAVE_INTERVAL_MS) saveTrail(now)
    }

    /** 附加信息（环境、当前车型等）；value 为 null 表示删除 */
    fun setContext(key: String, value: String?) = guard {
        context = if (value == null) context - key else context + (key to Masker.maskText(value))
        saveTrail(clock.nowMillis())
    }

    /** 只保存用户 id 的哈希：能统计影响人数、按人查问题，但拿到日志的人反推不出账号 */
    fun setUser(userId: String?) {
        val hashed = userId?.let { com.carai.app.core.crypto.Digest.sha256Hex("crash:$it").take(12) }
        setContext("user", hashed)
        if (uploadEnabled) guard { sink?.setUserId(hashed) }
    }

    /**
     * 导入原生侧写在 [nativeDir] 的崩溃文件。启动时调用一次（上次运行的崩溃）；
     * 进程没有退出的 Kuikly 异常，宿主写完文件后也会触发（[live] = true，用本次运行的轨迹）。
     */
    fun importNative(live: Boolean = false) = guard {
        val dir = nativeDir(files)
        files.list(dir).filter { it.endsWith(".json") }.sorted().forEach { name ->
            val path = Paths.join(dir, name)
            val crash = files.readText(path)?.let { AppJson.decodeOrNull<NativeCrash>(it) }
            // 先删再处理：某个文件若让导入崩溃，不能每次启动都重来
            files.delete(path)
            if (crash != null) {
                // 鸿蒙的原生崩溃由系统在启动几秒后才告知，也走 live 导入，但它属于上次运行
                val current = live && crash.time !in 1 until startedAt
                if (current && crash.kind == CrashKind.FATAL) onFatal()
                add(
                    crash.kind, crash.source, crash.type.substringAfterLast('.'), crash.message, crash.stack,
                    if (crash.time > 0) crash.time else clock.nowMillis(),
                    if (current) trail else lastTrail, if (current) currentContext() else lastContext,
                )
            }
        }
    }

    fun clear() = guard {
        _records.value = emptyList()
        kv.remove(KEY_RECORDS)
    }

    /** 启动后台上报：允许上报时、有新记录时触发。进程级调用一次 */
    fun start(scope: CoroutineScope): Job = scope.launch {
        while (true) {
            signal.receive()
            // 等几秒再发：启动阶段不抢网络，连续的异常合并成一次请求
            delay(UPLOAD_DELAY_MS)
            flush()
        }
    }

    /** 上报本地未报的记录，返回成功条数。未同意隐私协议或没有通道时什么都不做 */
    suspend fun flush(): Int {
        val target = uploader ?: return 0
        if (!uploadEnabled || !uploading.tryLock()) return 0
        try {
            val batch = _records.value.filter { it.pending }.take(UPLOAD_BATCH)
            if (batch.isEmpty()) return 0
            val ok = try {
                target.upload(batch)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                false
            }
            if (!ok) return 0
            val sent = batch.associate { it.id to it.count }
            // 上传期间同一问题可能又发生：只标记已发出的次数
            update { list -> list.map { r -> sent[r.id]?.let { r.copy(reportedCount = it) } ?: r } }
            return batch.size
        } finally {
            uploading.unlock()
        }
    }

    private fun capture(kind: CrashKind, source: String, error: Throwable, note: String) {
        if (error is CancellationException) return
        guard {
            val type = error::class.simpleName ?: "Throwable"
            val message = listOf(note, error.message.orEmpty()).filter { it.isNotBlank() }.joinToString(" | ")
            log.w("captured $source $type: $message")
            add(kind, source, type, message, error.stackTraceToString(), clock.nowMillis(), trail, currentContext())
        }
    }

    private fun add(
        kind: CrashKind, source: String, type: String, message: String, stack: String,
        time: Long, crumbs: List<Breadcrumb>, ctx: Map<String, String>,
    ) {
        // 循环里反复抛的异常会把存储和流量打满；致命的不限（每次运行最多一次）
        if (kind == CrashKind.NON_FATAL && ++sessionReports > MAX_NON_FATAL_PER_SESSION) return
        val print = fingerprint(type, stack)
        val old = _records.value.firstOrNull { it.fingerprint == print && it.kind == kind }
        val record = CrashRecord(
            id = old?.id ?: Ids.uuid(),
            kind = kind,
            source = source,
            type = type,
            message = Masker.maskText(message).take(MAX_MESSAGE_CHARS),
            stack = Masker.maskText(stack).take(MAX_STACK_CHARS),
            fingerprint = print,
            timeMillis = time,
            firstTimeMillis = old?.firstTimeMillis ?: time,
            count = (old?.count ?: 0) + 1,
            reportedCount = old?.reportedCount ?: 0,
            breadcrumbs = crumbs,
            context = ctx,
        )
        update { list -> (listOf(record) + list.filterNot { it.id == record.id }).take(MAX_RECORDS) }
        if (uploadEnabled) guard { sink?.report(record) }
        signal.trySend(Unit)
    }

    private fun currentContext(): Map<String, String> = baseContext() + context

    private fun update(transform: (List<CrashRecord>) -> List<CrashRecord>) {
        _records.update(transform)
        kv.putObject(KEY_RECORDS, _records.value)
    }

    private fun saveTrail(now: Long) {
        savedAt = now
        kv.putObject(KEY_TRAIL, trail)
        kv.putObject(KEY_CONTEXT, currentContext())
    }

    private inline fun guard(block: () -> Unit) {
        try {
            block()
        } catch (_: Throwable) {
            // 见类注释：监控自身不能再制造崩溃
        }
    }

    companion object {
        const val TYPE_PAGE = "page"
        const val TYPE_CLICK = "click"
        const val TYPE_HTTP = "http"
        const val TYPE_LOG = "log"

        /** 原生崩溃文件目录；三端原生代码写同一个相对路径（filesDir/crash） */
        fun nativeDir(files: FileSystem): String = Paths.join(files.filesDir, "crash")

        private const val KEY_RECORDS = "records"
        private const val KEY_TRAIL = "trail"
        private const val KEY_CONTEXT = "context"
        private const val MAX_RECORDS = 20
        private const val MAX_CRUMBS = 40
        private const val MAX_CRUMB_CHARS = 200
        private const val MAX_MESSAGE_CHARS = 500
        private const val MAX_STACK_CHARS = 8_000
        private const val MAX_NON_FATAL_PER_SESSION = 50
        private const val SAVE_INTERVAL_MS = 2_000L
        private const val UPLOAD_DELAY_MS = 3_000L
        private const val UPLOAD_BATCH = 10
    }
}

/** 单测 / 预览用：记录上传内容 */
class FakeCrashUploader(var succeed: Boolean = true) : CrashUploader {
    val uploaded = mutableListOf<CrashRecord>()
    override suspend fun upload(records: List<CrashRecord>): Boolean {
        if (succeed) uploaded += records
        return succeed
    }
}
