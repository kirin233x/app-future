package com.carai.app.core.scan

import com.carai.app.core.log.Logger
import com.carai.app.core.result.appCatching
import com.carai.app.core.result.getOrNull
import com.carai.app.core.result.onFailure
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * 每个路由实例自己的扫码登记表。业务只把码翻译成 App 内的相对路径，
 * 打开页面、对外开放范围和前置条件仍由路由统一处理。
 */
class ScanSchemes internal constructor(private val appScheme: String) {
    private val handlers = MutableStateFlow<Map<String, (String) -> String?>>(emptyMap())
    private val log = Logger("ScanSchemes")

    /**
     * 模块初始化时登记一次。[scheme] 不带 `://`，不区分大小写。
     * [handler] 收到 `://` 后的原文，校验后返回应用内相对路径（可带查询参数），无法识别时返回 null。
     * 只做同步解析，不在这里跳转或执行业务操作。
     */
    fun register(scheme: String, handler: (payload: String) -> String?) {
        require(NAME.matches(scheme)) { "扫码 scheme 格式不合法：$scheme" }
        val key = scheme.lowercase()
        require(!key.equals(appScheme, ignoreCase = true) && key !in RESERVED) { "扫码 scheme 已保留：$scheme" }
        handlers.update {
            require(key !in it) { "扫码 scheme 重复：$scheme" }
            it + (key to handler)
        }
    }

    /** 未登记的链接交回原有 Deep Link 规则。只转换一次，避免业务之间互相转发。 */
    internal fun resolve(url: String): String? {
        val text = url.trim()
        if (text.length > MAX_LENGTH || text.any { it.isISOControl() }) return null
        val separator = text.indexOf("://")
        if (separator <= 0) return null
        val scheme = text.substring(0, separator)
        if (!NAME.matches(scheme)) return null
        val handler = handlers.value[scheme.lowercase()] ?: return text
        val payload = text.substring(separator + 3)
        if (payload.isBlank()) return null
        val path = appCatching { handler(payload) }
            .onFailure { log.w("扫码解析失败：$scheme") }
            .getOrNull() ?: return null
        val target = path.substringBefore('?').substringBefore('#').trim('/')
        if (target.isBlank() || path.startsWith("//") || "://" in path) return null
        return "$appScheme://$path"
    }

    private companion object {
        const val MAX_LENGTH = 2048
        val NAME = Regex("""[A-Za-z][A-Za-z0-9+.\-]*""")
        val RESERVED = setOf(
            "http", "https", "javascript", "file", "content", "data", "intent",
            "blob", "about", "resource", "chrome", "view-source",
        )
    }
}
