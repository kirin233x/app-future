package com.carai.app.core.log

import com.carai.app.core.mask.Masker
import com.carai.app.core.storage.FileSystem
import com.carai.app.core.storage.Paths
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.DateTimes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [maxFileBytes] 写满就换下一个文件；最多留 [maxFiles] 个，超过 [keepDays] 天的删掉 */
data class FileLogOptions(val maxFileBytes: Long = 512 * 1024, val maxFiles: Int = 6, val keepDays: Int = 7, val minLevel: LogLevel = LogLevel.INFO)

/**
 * 日志落盘，存在 `filesDir/logs/`，用户提交反馈时可以附带上传。
 *
 * - 只写脱敏后的内容，异常堆栈也会再脱敏一次。
 * - 先放内存，攒 1 秒再一起写，不会每条日志都读写磁盘；进程被杀最多丢最后 1 秒（崩溃现场由 CrashReporter 另外记录）。
 * - 文件名 `20261226-0.log`，按名字排序就是时间顺序。
 */
class FileLogSink(private val files: FileSystem, private val clock: AppClock, private val options: FileLogOptions = FileLogOptions()) : LogSink {
    override val retained: Boolean get() = true

    val dir: String by lazy { Paths.join(files.filesDir, "logs") }

    // 各线程都会写日志，写文件只在 flush 的调用线程；用 StateFlow 的原子更新交接
    private val pending = MutableStateFlow<List<String>>(emptyList())
    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** 导出后换新文件：正在上传的文件不能再变长 */
    private val sealed = MutableStateFlow<String?>(null)

    override fun log(level: LogLevel, tag: String, message: String, throwable: Throwable?) {
        if (level.priority < options.minLevel.priority) return
        val stack = throwable?.let { "\n" + Masker.maskText(it.stackTraceToString().take(MAX_STACK)) }.orEmpty()
        val line = "${DateTimes.format(clock.now(), "MM-dd HH:mm:ss.SSS")} ${level.label}/$tag: ${message.take(MAX_MESSAGE)}$stack\n"
        pending.update { (it + line).takeLast(MAX_PENDING) }
        wake.trySend(Unit)
    }

    /** 开始写盘。[scope] 是进程级的，由 AppRuntime 调用一次；没调用时只在内存里留最近的 [MAX_PENDING] 条 */
    fun start(scope: CoroutineScope) {
        scope.launch {
            prune()
            for (signal in wake) {
                delay(FLUSH_DELAY_MS)
                flush()
            }
        }
    }

    /** 立即写盘。必须在能调原生 Module 的线程（Kuikly 线程或主线程） */
    fun flush() {
        val lines = pending.getAndUpdate { emptyList() }
        if (lines.isEmpty()) return
        val target = currentFile()
        files.writeText(target, lines.joinToString(""), append = true)
    }

    /** 可以上传的日志文件，旧的在前，总大小不超过 [maxBytes]。之后的日志会写进新文件 */
    fun export(maxBytes: Long = 2 * 1024 * 1024): List<String> {
        flush()
        val all = names()
        sealed.value = all.lastOrNull()
        var total = 0L
        return all.map { Paths.join(dir, it) }.reversed().takeWhile { total += files.size(it); total <= maxBytes }.reversed()
    }

    fun clear() {
        pending.value = emptyList()
        files.delete(dir)
    }

    private fun names() = files.list(dir).filter { it.endsWith(EXT) }.sortedWith(compareBy({ it.substringBefore('-') }, ::indexOf))

    /** 今天最新的文件；写满了或刚导出过就用下一个编号 */
    private fun currentFile(): String {
        val today = DateTimes.format(clock.now(), DAY)
        val last = names().lastOrNull { it.startsWith("$today-") } ?: return Paths.join(dir, "$today-0$EXT")
        if (last != sealed.value && files.size(Paths.join(dir, last)) < options.maxFileBytes) return Paths.join(dir, last)
        prune(keep = options.maxFiles - 1)
        return Paths.join(dir, "$today-${indexOf(last) + 1}$EXT")
    }

    private fun indexOf(name: String) = name.substringAfter('-').removeSuffix(EXT).toIntOrNull() ?: 0

    private fun prune(keep: Int = options.maxFiles) {
        val oldest = DateTimes.formatMillis(clock.now().toEpochMilliseconds() - options.keepDays * DAY_MS, DAY)
        val all = names()
        all.filterIndexed { i, name -> i < all.size - keep || name.substringBefore('-') < oldest }.forEach { files.delete(Paths.join(dir, it)) }
    }

    private companion object {
        const val EXT = ".log"
        const val DAY = "yyyyMMdd"
        const val DAY_MS = 86_400_000L
        const val FLUSH_DELAY_MS = 1_000L
        const val MAX_PENDING = 500
        const val MAX_MESSAGE = 4_000
        const val MAX_STACK = 4_000
    }
}
