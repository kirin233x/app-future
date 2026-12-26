package com.carai.app.core.log

import com.carai.app.core.mask.Masker
import kotlinx.datetime.Clock

/** 日志级别，数值与 Android Log 对齐 */
enum class LogLevel(val priority: Int, val label: String) {
    VERBOSE(2, "V"), DEBUG(3, "D"), INFO(4, "I"), WARN(5, "W"), ERROR(6, "E");
}

/** 日志输出端。各端宿主通过 Kuikly KLog 接到原生日志（Android Logcat / iOS NSLog / 鸿蒙 hilog）。 */
fun interface LogSink {
    /** true = 日志会留存或离开手机（内存日志随反馈上传、崩溃轨迹），永远只给脱敏后的内容 */
    val retained: Boolean get() = false

    fun log(level: LogLevel, tag: String, message: String, throwable: Throwable?)
}

/** 默认输出：println（单测、未安装平台能力时使用） */
object ConsoleLogSink : LogSink {
    override fun log(level: LogLevel, tag: String, message: String, throwable: Throwable?) {
        println("${level.label}/$tag: $message" + (throwable?.let { "\n${it.stackTraceToString()}" } ?: ""))
    }
}

/**
 * 全局日志门面。业务代码统一用 [Log] 或 [Logger]，不要直接用 println / KLog。
 *
 * ```
 * private val log = Logger("Login")
 * log.i("start login, phone=${phone.maskPhone()}")
 * log.e("login failed", error)
 * ```
 * 注意：不要打印 token、密码、完整手机号等敏感信息（用 util/Strings 里的 mask 方法）。
 */
object Log {
    /** 低于该级别的日志直接丢弃（release 包可调到 INFO） */
    var minLevel: LogLevel = LogLevel.DEBUG

    /** 整体替换（不可变列表），避免多线程下边遍历边修改 */
    var sinks: List<LogSink> = listOf(ConsoleLogSink)

    /** 自动脱敏（手机号 / 身份证 / 银行卡 / 邮箱），见 [com.carai.app.core.mask.Masker.maskText]。默认开启 */
    var maskSensitive: Boolean = true

    fun isLoggable(level: LogLevel): Boolean = level.priority >= minLevel.priority

    /** [raw] 未脱敏的原文，只给本机控制台；不传就都用 [message] */
    fun log(level: LogLevel, tag: String, message: String, throwable: Throwable? = null, raw: String? = null) {
        if (!isLoggable(level)) return
        val text = if (maskSensitive) Masker.maskText(message) else message
        for (sink in sinks) {
            try {
                sink.log(level, tag, if (raw != null && !sink.retained) raw else text, throwable)
            } catch (_: Throwable) {
                // 日志不能影响业务
            }
        }
    }

    fun v(tag: String, message: String) = log(LogLevel.VERBOSE, tag, message)
    fun d(tag: String, message: String) = log(LogLevel.DEBUG, tag, message)
    fun i(tag: String, message: String) = log(LogLevel.INFO, tag, message)
    fun w(tag: String, message: String, throwable: Throwable? = null) = log(LogLevel.WARN, tag, message, throwable)
    fun e(tag: String, message: String, throwable: Throwable? = null) = log(LogLevel.ERROR, tag, message, throwable)
}

/** 带固定 tag 的日志器，惰性版本在级别不够时不会拼接字符串 */
class Logger(val tag: String) {
    fun v(message: String) = Log.v(tag, message)
    fun d(message: String) = Log.d(tag, message)
    fun i(message: String) = Log.i(tag, message)
    fun w(message: String, throwable: Throwable? = null) = Log.w(tag, message, throwable)
    fun e(message: String, throwable: Throwable? = null) = Log.e(tag, message, throwable)

    inline fun d(message: () -> String) {
        if (Log.isLoggable(LogLevel.DEBUG)) Log.d(tag, message())
    }
}

/** 一条日志（内存日志用） */
data class LogEntry(val timeMillis: Long, val level: LogLevel, val tag: String, val message: String)

/**
 * 内存环形日志：保留最近 [capacity] 条，给调试面板 / 问题反馈上传用。
 * CoreGraph 默认挂一个，通过 `core.memoryLog.entries()` 读取。
 */
class MemoryLogSink(private val capacity: Int = 500, private val minLevel: LogLevel = LogLevel.DEBUG) : LogSink {
    override val retained: Boolean get() = true

    // 写时复制：Kuikly 线程与宿主主线程都会写日志
    private var buffer: List<LogEntry> = emptyList()

    override fun log(level: LogLevel, tag: String, message: String, throwable: Throwable?) {
        if (level.priority < minLevel.priority) return
        val text = if (throwable != null) "$message | ${Masker.maskText(throwable.message.orEmpty())}" else message
        val entry = LogEntry(Clock.System.now().toEpochMilliseconds(), level, tag, text)
        buffer = if (buffer.size < capacity) buffer + entry else buffer.drop(buffer.size - capacity + 1) + entry
    }

    /** 最新的在最后 */
    fun entries(): List<LogEntry> = buffer

    fun clear() {
        buffer = emptyList()
    }

    /** 导出为纯文本（反馈上传） */
    fun dump(): String = buffer.joinToString("\n") { "${it.timeMillis} ${it.level.label}/${it.tag}: ${it.message}" }
}
