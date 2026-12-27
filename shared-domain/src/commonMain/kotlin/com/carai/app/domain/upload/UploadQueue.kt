package com.carai.app.domain.upload

import com.carai.app.core.cache.isUnreachable
import com.carai.app.core.i18n.i18n
import com.carai.app.core.net.Backoff
import com.carai.app.core.net.NetworkMonitor
import com.carai.app.core.platform.NetworkType
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.storage.KeptFiles
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.time.AppClock
import com.carai.app.core.util.Ids
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

enum class UploadState { WAITING, PAUSED, FAILED, DONE }

/**
 * 一张要上传的图。
 * @param id 幂等键：重试时不变，服务端据此只存一份
 * @param group 归属，如一篇草稿；文件在 `core.keptFiles` 的同名目录里
 * @param userId 加入时的登录用户，只在该用户登录时上传
 */
@Serializable
data class UploadTask(
    val id: String, val group: String, val file: String, val scene: UploadScene, val userId: String?, val createdAtMillis: Long,
    val state: UploadState = UploadState.WAITING, val url: String = "", val error: String = "",
)

/**
 * 离开页面、断网、杀进程后还要继续的图片上传：
 * ```
 * val file = queue.keep(group, picked.path)                       // 移到不会被清理的目录
 * queue.upload(group, file, UploadScene.POST) { progress = it }   // 等结果；页面离开不影响上传，回来再调一次接着等
 * queue.finish(group)                                             // 提交成功或不要了：取消上传、删文件
 * ```
 * 服务端不支持分片，失败后整个文件重传。App 切到后台后能传多久由系统决定，没传完的下次打开继续。
 * 点赞这类小的写操作用 `core.offline`；控车、支付都不能放进来。
 */
class UploadQueue(
    private val repo: UploadRepository,
    private val kv: KeyValueStore,
    private val kept: KeptFiles,
    private val network: NetworkMonitor,
    private val clock: AppClock,
    private val userId: () -> String?,
) {
    private val signal = Channel<Unit>(Channel.CONFLATED)
    private val _tasks = MutableStateFlow(kv.getObject<List<UploadTask>>(KEY).orEmpty())
    /** 全部任务（含其他账号的），按加入顺序；传完的留到 [finish] */
    val tasks: StateFlow<List<UploadTask>> = _tasks.asStateFlow()

    /** 上次运行留下的 */
    private val restored = _tasks.value.map { it.group }.toSet()
    /** 这次用过的归属：可能刚移好文件还没加入，启动清理不能删 */
    private val inUse = MutableStateFlow(emptySet<String>())
    private val progress = MutableStateFlow(emptyMap<String, Float>())

    /** 返回文件名；null = 存不下来 */
    fun keep(group: String, path: String): String? {
        inUse.update { it + group }
        return kept.keep(group, path)
    }

    fun path(group: String, file: String): String = kept.path(group, file)

    /** 加入（或继续暂停、失败的）并等到结束。取消等待不会取消上传，不要了用 [remove] */
    suspend fun upload(group: String, file: String, scene: UploadScene, onProgress: (Float) -> Unit = {}): AppResult<String> {
        val id = enqueue(group, file, scene)
        return coroutineScope {
            val report = launch { progress.collect { p -> p[id]?.let(onProgress) } }
            val end = _tasks.map { list -> list.firstOrNull { it.id == id } }.first { it?.state != UploadState.WAITING }
            report.cancel()
            when (end?.state) {
                UploadState.DONE -> AppResult.Success(end.url)
                UploadState.FAILED -> AppResult.Failure(AppError.Platform("upload_failed", end.error))
                else -> AppResult.Failure(AppError.Cancelled())
            }
        }
    }

    private fun enqueue(group: String, file: String, scene: UploadScene): String {
        val new = UploadTask(Ids.uuid(), group, file, scene, userId(), clock.nowMillis())
        change { list ->
            if (list.none { it.same(group, file) }) list + new
            else list.map { if (it.same(group, file) && it.state != UploadState.DONE) it.copy(state = UploadState.WAITING, error = "") else it }
        }
        wake()
        return _tasks.value.first { it.same(group, file) }.id
    }

    /** 暂停；再调 [upload] 继续。重启后仍是暂停 */
    fun pause(group: String, file: String) {
        change { list -> list.map { if (it.same(group, file) && it.state == UploadState.WAITING) it.copy(state = UploadState.PAUSED) else it } }
        wake()
    }

    fun remove(group: String, file: String) {
        change { list -> list.filterNot { it.same(group, file) } }
        wake()
        kept.release(group, file)
    }

    fun finish(group: String) {
        change { list -> list.filterNot { it.group == group } }
        wake()
        kept.release(group)
    }

    /** 启动时调用：上次运行留下、名字以 [prefix] 开头、不是 [keep] 的，已经没有页面会用了。这次新加的不受影响 */
    fun dropOrphans(prefix: String, keep: String?) =
        restored.filter { g -> g.startsWith(prefix) && g != keep && _tasks.value.any { it.group == g && it.userId == userId() } }.forEach(::finish)

    /** 切换环境：地址都不能用了 */
    fun clear() = _tasks.value.map { it.group }.distinct().forEach(::finish)

    /** 登录后调用，继续该用户的上传 */
    fun wake() {
        signal.trySend(Unit)
    }

    /** 进程级调用一次，[scope] 不能随页面取消 */
    fun start(scope: CoroutineScope): Job = scope.launch {
        val expiredBefore = clock.nowMillis() - MAX_AGE_MS
        _tasks.value.groupBy { it.group }.filterValues { g -> g.all { it.createdAtMillis < expiredBefore } }.keys.forEach(::finish)
        kept.sweep(_tasks.value.map { it.group }.toSet() + inUse.value)
        launch { network.type.collect { wake() } }
        val running = HashMap<String, Job>()
        for (x in signal) {
            val uid = userId()
            val waiting = _tasks.value.filter { it.userId == uid && it.state == UploadState.WAITING }
            running.entries.filter { (id, job) -> !job.isActive || waiting.none { it.id == id } }.forEach { (id, job) -> job.cancel(); running.remove(id) }
            if (!network.isOnline) continue
            val parallel = if (network.type.value == NetworkType.CELLULAR) CELLULAR_PARALLEL else PARALLEL
            waiting.filter { it.id !in running }.take((parallel - running.size).coerceAtLeast(0)).forEach { task ->
                running[task.id] = launch { run(task) }.also { it.invokeOnCompletion { progress.update { p -> p - task.id }; wake() } }
            }
        }
    }

    private suspend fun run(task: UploadTask) {
        if (!kept.exists(task.group, task.file)) return end(task) { it.copy(state = UploadState.FAILED, error = i18n("upload_file_missing")) }
        val path = path(task.group, task.file)
        repeat(MAX_TRIES) { attempt ->
            val error = when (val r = repo.image(path, task.scene, { p -> progress.update { it + (task.id to p) } }, key = task.id)) {
                is AppResult.Success -> return end(task) { it.copy(state = UploadState.DONE, url = r.value) }
                is AppResult.Failure -> r.error
            }
            // 断网、登录失效：保留，恢复后由 wake 继续，不算失败次数
            if (!network.isOnline || userId() != task.userId) return
            if (!error.isUnreachable || attempt == MAX_TRIES - 1) return end(task) { it.copy(state = UploadState.FAILED, error = error.userMessage) }
            delay(Backoff.delayMs(attempt, RETRY_DELAY_MS))
        }
    }

    /** 传完时已经被暂停、取消的，以用户的操作为准 */
    private fun end(task: UploadTask, result: (UploadTask) -> UploadTask) =
        change { list -> list.map { if (it.id == task.id && it.state == UploadState.WAITING) result(it) else it } }

    private fun UploadTask.same(group: String, file: String) = this.group == group && this.file == file

    private fun change(transform: (List<UploadTask>) -> List<UploadTask>) {
        _tasks.update(transform)
        // 多个线程同时改时，保证最后落盘的是最新值
        do {
            val snapshot = _tasks.value
            kv.putObject(KEY, snapshot)
        } while (_tasks.value !== snapshot)
    }

    private companion object {
        const val KEY = "uploads"
        const val PARALLEL = 3
        const val CELLULAR_PARALLEL = 1
        const val MAX_TRIES = 4
        const val RETRY_DELAY_MS = 2_000L
        /** 和草稿的保存时间一致 */
        const val MAX_AGE_MS = 30L * 24 * 3600_000
    }
}
