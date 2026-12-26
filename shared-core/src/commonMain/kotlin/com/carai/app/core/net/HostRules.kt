package com.carai.app.core.net

import com.carai.app.core.util.Codec
import com.carai.app.core.crypto.Digest
import com.carai.app.core.log.Log
import com.carai.app.core.time.AppClock
import com.carai.app.core.util.Ids
import kotlin.concurrent.Volatile

/**
 * 一组域名的专属配置：请求头（AK / 签名、渠道号）和证书。
 *
 * @param hosts 域名。`api.x.com` 只匹配它自己；`*.x.com` 匹配所有子域名，不含 `x.com`
 * @param headers 每次发送前求值，重试会重新计算（签名里的时间不会过期）。调用方自己写了同名请求头时以调用方为准
 * @param tls 自签名证书 / 公钥固定
 * @param allowHttp 默认只给 https 加请求头：http 是明文，密钥会被同一网络里的人看到
 */
class HostRule(
    val hosts: List<String>,
    val headers: ((HttpRequest) -> Map<String, String>)? = null,
    val tls: TlsTrust? = null,
    val allowHttp: Boolean = false,
) {
    internal fun matches(host: String): Boolean = hosts.any { p ->
        val pattern = p.lowercase()
        if (pattern.startsWith("*.")) host.endsWith(pattern.drop(1)) && host.length > pattern.length - 1 else host == pattern
    }
}

/**
 * 证书校验配置，原生端执行。证书和公钥都写时都要通过；域名是否匹配、是否过期照常检查。完全不校验用 [SKIP]。
 *
 * @param certificates 额外信任的证书（PEM 文本）：自签名证书本身，或签发它的内部 CA。系统信任的证书仍然有效
 * @param pins 公钥固定：`sha256/` + 公钥 SHA-256 的 Base64。证书链里要有其中一个，否则拒绝连接；至少写两个（在用的 + 备用的）
 */
class TlsTrust private constructor(val certificates: List<String>, val pins: List<String>, val skipVerify: Boolean) {
    constructor(certificates: List<String> = emptyList(), pins: List<String> = emptyList()) : this(certificates, pins, false) {
        require(certificates.isNotEmpty() || pins.isNotEmpty()) { "certificates 和 pins 不能都为空" }
        certificates.forEach {
            require("PRIVATE KEY" !in it) { "只放证书，不能把私钥打进 App" }
            require("-----BEGIN CERTIFICATE-----" in it) { "证书必须是 PEM 格式" }
        }
        pins.forEach { pin ->
            val hash = runCatching { Codec.base64Decode(pin.removePrefix(PIN_PREFIX)) }.getOrNull()
            require(pin.startsWith(PIN_PREFIX) && hash?.size == 32) { "公钥固定的格式是 sha256/<Base64>：$pin" }
        }
    }

    companion object {
        private const val PIN_PREFIX = "sha256/"

        /** 跳过校验：什么证书都接受，中间人可以看到并修改全部内容。只在调试包生效，正式包按系统默认校验 */
        val SKIP = TlsTrust(emptyList(), emptyList(), skipVerify = true)
    }
}

/** 按域名的配置表（`core.hosts`），启动时登记，对所有 HttpClient 生效 */
class HostRules {
    @Volatile
    private var rules: List<HostRule> = emptyList()

    /** 是否允许跳过证书校验，由 AppGraph 按包类型设置，正式包为 false */
    var allowSkipVerify: Boolean = false

    /** 调试面板的开关：所有域名都跳过 */
    var skipAll: () -> Boolean = { false }

    internal fun tlsFor(url: String): TlsTrust? = when {
        !url.startsWith("https://", ignoreCase = true) -> null
        allowSkipVerify && skipAll() -> TlsTrust.SKIP
        else -> matching(url).firstNotNullOfOrNull { it.tls }?.takeIf { !it.skipVerify || allowSkipVerify }
    }

    fun add(rule: HostRule) {
        rules = rules + rule
    }

    fun matching(url: String): List<HostRule> = Url.host(url).let { host -> rules.filter { it.matches(host) } }
}

/** 按 [HostRules] 加请求头、带上证书配置。由 CoreGraph 放在重试之后、日志之前：日志里能看到加了什么 */
class HostRulesInterceptor(private val rules: HostRules) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): HttpResponse {
        val req = chain.request
        val matched = rules.matching(req.url)
        val tls = rules.tlsFor(req.url)
        if (matched.isEmpty() && tls == null) return chain.proceed(req)
        if (tls?.skipVerify == true) Log.w("Http", "已跳过 ${Url.host(req.url)} 的证书校验（仅调试包）")
        val builder = req.newBuilder()
        val secure = req.url.startsWith("https://", ignoreCase = true)
        matched.forEach { rule ->
            val provider = rule.headers ?: return@forEach
            if (!secure && !rule.allowHttp) {
                Log.w("Http", "${Url.host(req.url)} 不是 https，没有加专属请求头")
                return@forEach
            }
            provider(req).forEach { (k, v) -> if (builder.headers.keys.none { it.equals(k, ignoreCase = true) }) builder.header(k, v) }
        }
        builder.tls = tls
        return chain.proceed(builder.build())
    }
}

/**
 * AK / SK 签名：SK 只参与计算，不发送。
 *
 * 待签名文本（换行连接）：方法、路径、排序后的查询参数、时间戳（毫秒）、随机串、请求体的 SHA-256（十六进制；上传文件时为 `UNSIGNED`）。
 * 签名 = HMAC-SHA256(SK, 文本) 的十六进制。服务端约定不同就改 [headers]。
 */
class AkSkSigner(private val accessKey: String, private val secretKey: String, private val clock: AppClock, private val nonce: () -> String = { Ids.short() }) {
    fun headers(request: HttpRequest): Map<String, String> {
        val time = clock.nowMillis().toString()
        val nonce = nonce()
        return mapOf(
            "X-Access-Key" to accessKey,
            "X-Timestamp" to time,
            "X-Nonce" to nonce,
            "X-Signature" to Digest.hmacSha256Hex(secretKey, textToSign(request, time, nonce)),
        )
    }

    internal fun textToSign(request: HttpRequest, time: String, nonce: String): String {
        val query = request.url.substringBefore('#').substringAfter('?', "").split('&').filter { it.isNotEmpty() }.sorted().joinToString("&")
        val bodyHash = if (request.isUpload) "UNSIGNED" else Codec.hex(Digest.sha256(request.body ?: ByteArray(0)))
        return listOf(request.method.name, Url.path(request.url), query, time, nonce, bodyHash).joinToString("\n")
    }
}
