package com.carai.app.core.net

import com.carai.app.core.log.Log
import com.carai.app.core.log.LogLevel
import com.carai.app.core.mask.Masker
import com.carai.app.core.storage.KeyValueStore
import kotlinx.coroutines.CancellationException
import kotlin.time.TimeSource

/**
 * 请求日志打印什么。
 * @param mask 是否脱敏（规则见 `core.mask` 的 MaskField）。false 只影响本机控制台，内存日志和崩溃轨迹始终脱敏
 * @param maxBodyChars body 超过后截断
 */
data class HttpLogOptions(
    val level: LogLevel = LogLevel.DEBUG,
    val headers: Boolean = true,
    val body: Boolean = true,
    val mask: Boolean = true,
    val maxBodyChars: Int = 8_000,
)

/** 调试包可在调试面板里改、重启后保持；正式包固定：只有请求行和结果行，必须脱敏 */
class HttpLogSettings(private val kv: KeyValueStore, private val debug: Boolean) {
    var headers: Boolean
        get() = debug && kv.getBoolean(HEADERS, true)
        set(value) = save(HEADERS, value)
    var body: Boolean
        get() = debug && kv.getBoolean(BODY, true)
        set(value) = save(BODY, value)
    var mask: Boolean
        get() = !debug || kv.getBoolean(MASK, true)
        set(value) = save(MASK, value)

    // 每个请求都要读，不能每次都查 KV
    private var current: HttpLogOptions? = null

    fun options(): HttpLogOptions =
        current ?: HttpLogOptions(if (debug) LogLevel.DEBUG else LogLevel.INFO, headers, body, mask).also { current = it }

    private fun save(key: String, value: Boolean) {
        kv.putBoolean(key, value)
        current = null
    }

    private companion object {
        const val HEADERS = "http_log_headers"
        const val BODY = "http_log_body"
        const val MASK = "http_log_mask"
    }
}

/**
 * 请求日志。放在拦截器链的最里层，打印的就是真正发出去的内容，重试的每一次都有记录。
 *
 * 每次发送有唯一的 key（`k3Fa…`，重发是 `k3Fa…#2`），**每一行都带着它**，按 key 过滤就是这个请求的全部：
 * ```
 * --> [k3Fa] POST https://api.x.com/v1/login
 *     [k3Fa] query: from=home
 *     [k3Fa] header Authorization: ***
 *     [k3Fa] body: {"phone":"138****5678"}
 * <-- [k3Fa] 200 POST https://api.x.com/v1/login (132ms, 256B)
 *     [k3Fa] body: {...}
 * ```
 */
class LoggingInterceptor(private val options: () -> HttpLogOptions) : Interceptor {
    constructor(options: HttpLogOptions = HttpLogOptions()) : this({ options })

    override suspend fun intercept(chain: Interceptor.Chain): HttpResponse {
        val req = chain.request
        val o = options()
        val key = req.nextSendKey()
        val action = "${req.method} ${Masker.maskText(req.url.substringBefore('?'))}"
        print(o) { mask -> requestLines(key, action, req, o, mask) }
        val start = TimeSource.Monotonic.markNow()
        val response = try {
            chain.proceed(req)
        } catch (e: CancellationException) {
            // 离开页面取消请求不是失败
            print(o) { listOf("<-- [$key] CANCELLED $action (${start.elapsedNow().inWholeMilliseconds}ms)") }
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "<-- [$key] FAILED $action (${start.elapsedNow().inWholeMilliseconds}ms): ${e::class.simpleName}")
            print(o) { listOf("    [$key] error: ${e.message}") }
            throw e
        }
        val cost = start.elapsedNow().inWholeMilliseconds
        print(o) { mask -> responseLines(key, action, response, cost, o, mask) }
        return response
    }

    private fun requestLines(key: String, action: String, req: HttpRequest, o: HttpLogOptions, mask: Boolean) = buildList {
        add("--> [$key] $action")
        val query = req.url.substringAfter('?', "")
        if (query.isNotEmpty() && (o.body || o.headers)) add("    [$key] query: ${if (mask) Masker.maskQuery(query) else query}")
        if (o.headers) addHeaders(key, req.headers, mask)
        if (o.body) {
            req.multipart?.forEach { p ->
                add("    [$key] part ${p.name}: " + (p.filePath?.let { "file ${p.fileName} (${p.contentType})" } ?: p.value.orEmpty().let { if (mask) Masker.maskField(p.name, it) else it }))
            }
            req.downloadTo?.let { add("    [$key] save to: $it") }
            addBody(key, req.body, contentType(req.headers), o, mask)
        }
    }

    private fun responseLines(key: String, action: String, res: HttpResponse, costMs: Long, o: HttpLogOptions, mask: Boolean) = buildList {
        add("<-- [$key] ${res.status} $action (${costMs}ms, ${res.savedPath?.let { "saved $it" } ?: "${res.body.size}B"})")
        if (o.headers) addHeaders(key, res.headers, mask)
        if (o.body) addBody(key, res.body, contentType(res.headers), o, mask)
    }

    private fun MutableList<String>.addHeaders(key: String, headers: Map<String, String>, mask: Boolean) =
        (if (mask) Masker.maskHeaders(headers) else headers).forEach { (k, v) -> add("    [$key] header $k: $v") }

    private fun MutableList<String>.addBody(key: String, body: ByteArray?, type: String, o: HttpLogOptions, mask: Boolean) {
        if (body == null || body.isEmpty()) return
        if (BINARY.any { type.startsWith(it) }) {
            add("    [$key] body: <$type ${body.size}B>")
            return
        }
        val raw = body.decodeToString()
        val text = when {
            !mask -> raw
            "x-www-form-urlencoded" in type -> Masker.maskQuery(raw)
            else -> Masker.maskContent(raw)
        }
        // 系统日志单条约 4KB 就截断，长内容分行，每行都带 key
        text.take(o.maxBodyChars).chunked(LINE_CHARS).forEachIndexed { i, part -> add("    [$key] body${if (i == 0) "" else "+$i"}: $part") }
        if (text.length > o.maxBodyChars) add("    [$key] body: …共 ${text.length} 字符，已截断")
    }

    private fun contentType(headers: Map<String, String>) =
        headers.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }?.value.orEmpty().lowercase()

    private fun print(o: HttpLogOptions, lines: (mask: Boolean) -> List<String>) {
        if (!Log.isLoggable(o.level)) return
        val masked = group(lines(true))
        if (o.mask) {
            masked.forEach { Log.log(o.level, TAG, it) }
            return
        }
        // 分组后条数可能不同，留存的和控制台的分别输出
        val raw = group(lines(false))
        repeat(maxOf(masked.size, raw.size)) { i -> Log.log(o.level, TAG, masked.getOrElse(i) { "" }, raw = raw.getOrElse(i) { "" }) }
    }

    /** 短行合并成一条日志，减少条数；单条不超过系统上限 */
    private fun group(lines: List<String>): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        lines.forEach { line ->
            if (sb.isNotEmpty() && sb.length + line.length > LINE_CHARS) {
                out += sb.toString()
                sb.clear()
            }
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(line)
        }
        if (sb.isNotEmpty()) out += sb.toString()
        return out
    }

    companion object {
        const val TAG = "Http"

        /** 中文 3 字节，1200 字符不超过 4KB */
        private const val LINE_CHARS = 1_200
        private val BINARY = listOf("image/", "video/", "audio/", "application/octet-stream", "application/pdf", "application/zip", "font/")
    }
}
