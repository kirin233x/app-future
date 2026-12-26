package com.carai.app.core.net

import com.carai.app.core.log.LogLevel
import com.carai.app.core.storage.KeyValueStore

/** 调试包可在调试面板里改、重启后保持；正式包固定：只有请求行和结果行，必须脱敏，必须校验证书 */
class HttpDebugSettings(private val kv: KeyValueStore, private val debug: Boolean) {
    var headers: Boolean
        get() = debug && kv.getBoolean(HEADERS, true)
        set(value) = save(HEADERS, value)
    var body: Boolean
        get() = debug && kv.getBoolean(BODY, true)
        set(value) = save(BODY, value)
    var mask: Boolean
        get() = !debug || kv.getBoolean(MASK, true)
        set(value) = save(MASK, value)

    /** 跳过所有域名的证书校验 */
    var skipTlsVerify: Boolean
        get() = debug && (skipTls ?: kv.getBoolean(SKIP_TLS, false).also { skipTls = it })
        set(value) {
            kv.putBoolean(SKIP_TLS, value)
            skipTls = value
        }

    // 每个请求都要读，不能每次都查 KV
    private var skipTls: Boolean? = null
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
        const val SKIP_TLS = "http_skip_tls_verify"
    }
}
