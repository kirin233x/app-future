package com.carai.app.core.util

/** 网页里的一个链接该怎么处理 */
enum class WebAction {
    /** 在当前网页里打开 */ LOAD,
    /** App 内链接，交给路由 */ APP,
    /** 交给系统 / 业务处理（拨号、地图、白名单外的网站） */ EXTERNAL,
    /** 丢弃 */ BLOCKED,
}

/**
 * 内嵌网页的地址规则。三端原生 View 只判断「能否就地打开」，其余链接都回到这里分类，保证三端一致。
 * @param allowedHosts 允许就地打开的域名（含子域名）；空 = 不限
 * @param allowHttp 是否允许明文 http，默认只允许 https
 */
data class WebUrlRules(val allowedHosts: List<String> = emptyList(), val allowHttp: Boolean = false, val appScheme: String = "carai") {
    fun classify(url: String): WebAction {
        val u = url.trim()
        val scheme = u.substringBefore(':', "").lowercase()
        return when {
            scheme == "https" || scheme == "http" && allowHttp -> when {
                hostOf(u).isNullOrEmpty() -> WebAction.BLOCKED
                hostAllowed(u) -> WebAction.LOAD
                else -> WebAction.EXTERNAL
            }
            u == "about:blank" -> WebAction.LOAD
            scheme == appScheme -> WebAction.APP
            // 这些 scheme 能读本地文件、执行脚本或拉起任意组件
            scheme.isEmpty() || scheme in DANGEROUS -> WebAction.BLOCKED
            else -> WebAction.EXTERNAL
        }
    }

    /**
     * 原生 View 交回来的链接。能就地打开的也会交回来，那是一个下载：网页视图不保存文件，转给系统浏览器
     */
    fun classifyHandedBack(url: String): WebAction = classify(url).let { if (it == WebAction.LOAD && url.trim() != "about:blank") WebAction.EXTERNAL else it }

    fun hostAllowed(url: String): Boolean {
        if (allowedHosts.isEmpty()) return true
        val host = hostOf(url) ?: return false
        return allowedHosts.any { val h = it.lowercase().trim('.'); h.isNotEmpty() && (host == h || host.endsWith(".$h")) }
    }

    companion object {
        private val DANGEROUS = setOf("http", "javascript", "file", "content", "data", "blob", "intent", "about", "view-source", "resource", "chrome")

        /** 取域名（小写，不含端口和用户信息）；不是带 `//` 的地址返回 null */
        fun hostOf(url: String): String? {
            val start = url.indexOf("://")
            if (start < 0) return null
            // 浏览器把反斜杠当作斜杠，不处理会被 https://evil.com\@good.com 绕过
            val authority = url.substring(start + 3).takeWhile { it != '/' && it != '\\' && it != '?' && it != '#' }
            return authority.substringAfterLast('@').substringBefore(':').lowercase()
        }
    }
}
