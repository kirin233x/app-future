package com.carai.app.core.crash

import com.carai.app.core.crypto.Digest
import kotlinx.serialization.Serializable

enum class CrashKind {
    /** 进程崩溃，或页面因未捕获异常无法继续 */
    FATAL,
    /** 已捕获、App 仍可用：协程异常、手动上报 */
    NON_FATAL,
    /** 主线程长时间无响应 */
    ANR,
}

/** 崩溃前的操作轨迹。[type]：page / click / http / log / state */
@Serializable
data class Breadcrumb(val timeMillis: Long, val type: String, val message: String)

/**
 * 一条崩溃记录（已脱敏）。同一问题（[fingerprint] 相同）合并计数，不重复占空间。
 * @param source 捕获位置：coroutine / manual / kuikly / android / ios / ohos
 * @param context 崩溃时的环境：版本、机型、系统、页面、语言、网络、用户（哈希）等
 */
@Serializable
data class CrashRecord(
    val id: String,
    val kind: CrashKind,
    val source: String,
    val type: String,
    val message: String,
    val stack: String,
    val fingerprint: String,
    val timeMillis: Long,
    val firstTimeMillis: Long = timeMillis,
    val count: Int = 1,
    /** 已上报的次数（按 [count] 计），小于 count 表示还有没报的 */
    val reportedCount: Int = 0,
    val breadcrumbs: List<Breadcrumb> = emptyList(),
    val context: Map<String, String> = emptyMap(),
) {
    val pending: Boolean get() = reportedCount < count

    /** 可复制的文本（调试面板、错误页） */
    fun dump(): String = buildString {
        appendLine("[$kind/$source] $type: $message")
        appendLine(context.entries.joinToString("  ") { "${it.key}=${it.value}" })
        if (count > 1) appendLine("count=$count")
        appendLine()
        appendLine(stack)
        if (breadcrumbs.isNotEmpty()) {
            appendLine()
            appendLine("-- breadcrumbs --")
            breadcrumbs.forEach { appendLine("${(it.timeMillis - timeMillis) / 1000.0}s ${it.type}  ${it.message}") }
        }
    }.trimEnd()
}

/** 原生侧写下的崩溃（`{source, kind, type, message, stack, time}`），下次启动或立即导入 */
@Serializable
data class NativeCrash(
    val source: String = "native",
    val kind: CrashKind = CrashKind.FATAL,
    val type: String = "",
    val message: String = "",
    val stack: String = "",
    val time: Long = 0,
)

/**
 * 问题指纹：异常类型 + 栈顶几帧。去掉行号、地址、闭包序号，这样小版本改动后同一问题仍能合并；
 * 不含 message，因为里面常有 id、长度等变化的内容。
 */
internal fun fingerprint(type: String, stack: String): String {
    val frames = stack.lineSequence()
        .map { it.trim() }
        .filter { it.startsWith("at ") || FRAME_INDEX.containsMatchIn(it) }
        .take(5)
        .map { line -> NUMBERS.replace(ADDRESS.replace(line, ""), "") }
        .joinToString("|")
    return Digest.md5Hex("$type|$frames").take(16)
}

private val FRAME_INDEX = Regex("^#?[0-9]+\\s")
private val ADDRESS = Regex("0x[0-9a-fA-F]+")
private val NUMBERS = Regex("[0-9]+")
