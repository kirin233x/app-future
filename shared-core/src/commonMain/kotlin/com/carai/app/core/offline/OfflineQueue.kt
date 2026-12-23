package com.carai.app.core.offline

import com.carai.app.core.cache.isUnreachable
import com.carai.app.core.json.AppJson
import com.carai.app.core.log.Logger
import com.carai.app.core.net.Backoff
import com.carai.app.core.net.NetworkMonitor
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.appCatching
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.time.AppClock
import com.carai.app.core.util.Ids
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * 一条待提交的写操作。
 * @param id 幂等键：重试时不变，放进请求头 `Idempotency-Key`，服务端据此只执行一次
 * @param mergeKey 相同的只保留最后一条（对同一帖子反复点赞 / 取消，只提交最终状态）
 * @param userId 入队时的登录用户，只在该用户登录时提交
 * @param attempts 服务器已经明确失败（5xx）的次数；断网不计
 */
@Serializable
data class OfflineTask(
    val id: String,
    val type: String,
    val payload: JsonElement,
    val mergeKey: String? = null,
    val userId: String? = null,
    val createdAtMillis: Long = 0,
    val attempts: Int = 0,
)

enum class DropReason {
    /** 服务器明确拒绝（4xx、业务错误），重试没有意义：帖子已删除、内容违规 */
    REJECTED,
    /** 服务器连续失败，超过最大次数 */
    EXHAUSTED,
    /** 放太久，提交已无意义 */
    EXPIRED,
}

/** 一种写操作的执行方式。[P] 是入队参数 */
abstract class OfflineHandler<P>(val type: String, val serializer: KSerializer<P>) {
    /** 提交到服务器；请求头带上 `Idempotency-Key: task.id` */
    abstract suspend fun execute(payload: P, task: OfflineTask): AppResult<*>

    /** 任务被放弃：在这里把乐观更新改回去，并提示用户。[error] 只有过期时为 null */
    open fun onDropped(payload: P, reason: DropReason, error: AppError?) {}
}

/**
 * 离线写队列：断网时把写操作（点赞、评论、发帖）存下来，恢复后按入队顺序提交，进程重启后继续。
 * ```
 * queue.register(LikeHandler(repo, events))                                     // AppGraph 里登记
 * queue.enqueue(LikeHandler.TYPE, LikePayload(id, true), LikePayload.serializer(), mergeKey = "like:$id")
 * ```
 * 只用于「晚一点成功也对」的操作。控车、支付、提交订单不能进队列：恢复网络时用户可能已经不想做了。
 */
class OfflineQueue(
    private val kv: KeyValueStore,
    private val clock: AppClock,
    private val network: NetworkMonitor,
    private val maxAttempts: Int = 10,
    private val maxAgeMs: Long = 7 * 24 * 3600_000L,
    private val maxTasks: Int = 200,
    private val userId: () -> String? = { null },
) {
    private val log = Logger("OfflineQueue")
    private val flushing = Mutex()
    private val signal = Channel<Unit>(Channel.CONFLATED)
    private var handlers: Map<String, OfflineHandler<*>> = emptyMap()

    private val _tasks = MutableStateFlow(kv.getObject<List<OfflineTask>>(KEY).orEmpty())
    /** 全部待提交任务（含其他账号的），按入队顺序 */
    val tasks: StateFlow<List<OfflineTask>> = _tasks.asStateFlow()

    fun register(handler: OfflineHandler<*>) {
        handlers = handlers + (handler.type to handler)
    }

    /** 入队；在线时会立即尝试提交。超过 [maxTasks] 时返回 null（不入队） */
    fun <P> enqueue(type: String, payload: P, serializer: KSerializer<P>, mergeKey: String? = null): OfflineTask? {
        val uid = userId()
        // 其他账号的任务不会被提交，过期后在这里清掉，免得一直占名额
        val expiredBefore = clock.nowMillis() - maxAgeMs
        if (_tasks.value.any { it.userId != uid && it.createdAtMillis < expiredBefore }) change { list -> list.filterNot { it.userId != uid && it.createdAtMillis < expiredBefore } }
        val rest = _tasks.value.filterNot { mergeKey != null && it.mergeKey == mergeKey && it.userId == uid }
        if (rest.size >= maxTasks) {
            log.w("queue is full, drop $type")
            return null
        }
        val task = OfflineTask(Ids.uuid(), type, AppJson.encodeToJsonElement(serializer, payload), mergeKey, uid, clock.nowMillis())
        change { list -> list.filterNot { mergeKey != null && it.mergeKey == mergeKey && it.userId == uid } + task }
        wake()
        return task
    }

    /** 当前用户是否有同一对象的待提交操作：有的话新操作也要入队，直接请求会被旧任务覆盖 */
    fun hasPending(mergeKey: String): Boolean = userId().let { uid -> _tasks.value.any { it.mergeKey == mergeKey && it.userId == uid } }

    /** 同一对象待提交操作的参数：重新拉到服务端数据（或读到旧缓存）时，用它把界面恢复成用户最后的选择 */
    fun <P> pending(mergeKey: String, serializer: KSerializer<P>): P? {
        val uid = userId()
        val task = _tasks.value.lastOrNull { it.mergeKey == mergeKey && it.userId == uid } ?: return null
        return runCatching { AppJson.decodeFromJsonElement(serializer, task.payload) }.getOrNull()
    }

    /** 用户主动撤销 */
    fun remove(id: String) = change { list -> list.filterNot { it.id == id } }

    fun clear() = change { emptyList() }

    /** 立即再试一次（登录成功、用户点「重试」） */
    fun wake() {
        signal.trySend(Unit)
    }

    /** 开始监听网络并自动提交。进程级调用一次，[scope] 不能随页面取消 */
    fun start(scope: CoroutineScope): Job = scope.launch {
        launch { network.online.collect { if (it) wake() } }
        while (true) {
            signal.receive()
            var round = 0
            while (network.isOnline && !flush()) {
                // 等待期间有新任务或重新联网，提前重试
                withTimeoutOrNull(Backoff.delayMs(round++, BASE_DELAY_MS)) { signal.receive() }
            }
        }
    }

    /**
     * 按顺序提交当前用户的任务。返回 false 表示服务器够不着、需要稍后再来；
     * true 表示没有可提交的了（或另一处正在提交）。
     */
    suspend fun flush(): Boolean {
        if (!flushing.tryLock()) return true
        try {
            while (true) {
                val uid = userId()
                val task = _tasks.value.firstOrNull { it.userId == uid && it.type in handlers } ?: return true
                if (!submit(task, handlers.getValue(task.type))) return false
            }
        } finally {
            flushing.unlock()
        }
    }

    /** 返回 false = 任务保留，停止本轮（保证顺序，不跳过它去提交后面的） */
    private suspend fun <P> submit(task: OfflineTask, handler: OfflineHandler<P>): Boolean {
        val payload = runCatching { AppJson.decodeFromJsonElement(handler.serializer, task.payload) }.getOrElse {
            log.e("cannot decode ${task.type}, drop", it)
            remove(task.id)
            return true
        }
        if (clock.nowMillis() - task.createdAtMillis > maxAgeMs) return drop(task, handler, payload, DropReason.EXPIRED, null)
        // 处理器抛出的异常当作服务器失败：计次后仍会放弃，不会卡住整个队列
        val result = when (val r = appCatching { handler.execute(payload, task) }) {
            is AppResult.Success -> r.value
            is AppResult.Failure -> r
        }
        val error = (result as? AppResult.Failure)?.error
        return when {
            error == null -> {
                log.i("${task.type} submitted")
                remove(task.id)
                true
            }
            // 断网不计次：离线一整天也不该丢；登录失效等重新登录后由 wake 继续
            error is AppError.Network || error is AppError.Unauthorized -> false
            error.isUnreachable || error is AppError.Unknown || error is AppError.Parse -> {
                val attempts = task.attempts + 1
                if (attempts >= maxAttempts) {
                    drop(task, handler, payload, DropReason.EXHAUSTED, error)
                } else {
                    change { list -> list.map { if (it.id == task.id) it.copy(attempts = attempts) else it } }
                    false
                }
            }
            else -> drop(task, handler, payload, DropReason.REJECTED, error)
        }
    }

    private fun <P> drop(task: OfflineTask, handler: OfflineHandler<P>, payload: P, reason: DropReason, error: AppError?): Boolean {
        log.w("${task.type} dropped: $reason ${error?.message.orEmpty()}")
        // 提交期间被更新的操作取代了：回滚会覆盖用户的新选择
        val superseded = _tasks.value.none { it.id == task.id }
        remove(task.id)
        if (!superseded) runCatching { handler.onDropped(payload, reason, error) }.onFailure { log.e("onDropped failed", it) }
        return true
    }

    private fun change(transform: (List<OfflineTask>) -> List<OfflineTask>) {
        _tasks.update(transform)
        // 多个线程同时改时，保证最后落盘的是最新值
        do {
            val snapshot = _tasks.value
            kv.putObject(KEY, snapshot)
        } while (_tasks.value !== snapshot)
    }

    private companion object {
        const val KEY = "tasks"
        const val BASE_DELAY_MS = 2_000L
    }
}
