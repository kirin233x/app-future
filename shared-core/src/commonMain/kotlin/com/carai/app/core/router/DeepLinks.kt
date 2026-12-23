package com.carai.app.core.router

import com.carai.app.core.net.Url

/** 链接来源。除 [APP] 外都按「外部不可信」处理：只能打开 [RouteMeta.exported] 的页面，来源会进埋点 */
enum class LinkSource(val id: String) {
    /** App 自己的代码或业务接口下发（Banner、宫格、消息列表） */
    APP("app"),
    /** 系统拉起：scheme、App Links / Universal Links / App Linking */
    SYSTEM("link"),
    PUSH("push"),
    H5("h5"),
    SCAN("scan");

    val isExternal: Boolean get() = this != APP

    companion object {
        /** 不认识的来源按外部处理 */
        fun of(id: String?): LinkSource = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

sealed interface LinkTarget {
    data class Page(val request: RouteRequest) : LinkTarget
    /** `carai://`：只是唤起 App，保持用户当前页面 */
    data object Wake : LinkTarget
    /** 是本 App 的链接，但没有对应页面（旧版本收到新链接、地址写错） */
    data object Unknown : LinkTarget
    /** 不是本 App 的链接，交给浏览器 / 系统 */
    data object NotOurs : LinkTarget
}

/** 一次外部链接打开（埋点用）。[page] 为 null 表示没有对应页面；不带参数，避免把用户数据写进埋点 */
data class LinkOpened(val source: LinkSource, val page: String?)

/**
 * 链接 → 页面。支持：
 * - `carai://page?k=v`（页面名直达）、`carai://post/12`（按 path 规则）
 * - `https://<域名>/post/12?k=v`：域名在 [hosts] 里、path 命中 [RouteMeta.links] 的规则；只认 https
 *
 * 链接内容不可信：保留参数（`_xxx`、`redirect`）丢弃；带用户信息 / 控制字符 / `..` / 超长的一律不解析。
 */
class DeepLinks(val scheme: String, private val routes: () -> Collection<RouteMeta>) {
    /** 本 App 的 https 域名（三端系统配置里也要声明同一个），小写 */
    var hosts: Set<String> = emptySet()

    fun resolve(url: String): LinkTarget {
        val text = url.trim()
        if (text.length > MAX_LENGTH || text.any { it.code < 0x20 || it.code == 0x7f }) return LinkTarget.NotOurs
        val sep = text.indexOf("://")
        if (sep <= 0) return LinkTarget.NotOurs
        val rest = text.substring(sep + 3).substringBefore('#')
        val location = rest.substringBefore('?')
        val query = parseQuery(rest.substringAfter('?', ""))
        return when (text.substring(0, sep).lowercase()) {
            scheme -> {
                val path = segments(location) ?: return LinkTarget.Unknown
                if (path.isEmpty()) LinkTarget.Wake else byName(path, query) ?: byPath(path, query) ?: LinkTarget.Unknown
            }
            "https" -> {
                val host = location.substringBefore('/').lowercase().removeSuffix(":443")
                if (host !in hosts) return LinkTarget.NotOurs
                val path = segments(location.substringAfter('/', "")) ?: return LinkTarget.Unknown
                byPath(path, query) ?: LinkTarget.Unknown
            }
            else -> LinkTarget.NotOurs
        }
    }

    private fun byName(path: List<String>, query: Map<String, String>): LinkTarget? {
        val name = path.joinToString("/")
        return routes().firstOrNull { it.page.equals(name, ignoreCase = true) }?.let { LinkTarget.Page(RouteRequest(it.page, query)) }
    }

    /** 多条规则命中时固定段多的优先：`/post/new` 先于 `/post/:id` */
    private fun byPath(path: List<String>, query: Map<String, String>): LinkTarget? =
        routes().asSequence()
            .flatMap { meta -> meta.links.asSequence().map { meta.page to it.trim('/').split('/').filter(String::isNotEmpty) } }
            .filter { (_, pattern) -> matches(pattern, path) }
            .maxByOrNull { (_, pattern) -> pattern.count { !it.startsWith(":") } }
            ?.let { (page, pattern) ->
                val captured = pattern.indices.filter { pattern[it].startsWith(":") }.associate { pattern[it].drop(1) to path[it] }
                LinkTarget.Page(RouteRequest(page, query + captured))
            }

    private fun matches(pattern: List<String>, path: List<String>) =
        pattern.size == path.size && pattern.indices.all { pattern[it].startsWith(":") || pattern[it].equals(path[it], ignoreCase = true) }

    /** 先按 `/` 拆再解码，编码过的 `%2F` 仍属于同一段；多余的斜杠忽略；含 `.` / `..` 返回 null */
    private fun segments(path: String): List<String>? =
        path.split('/').filter { it.isNotEmpty() }
            .map { Url.decode(it.replace("+", "%2B")) }
            .takeIf { list -> list.none { it == "." || it == ".." } }

    private fun parseQuery(query: String): Map<String, String> =
        query.split('&').filter { it.contains('=') }
            .associate { Url.decode(it.substringBefore('=')) to Url.decode(it.substringAfter('=')) }
            .filterKeys { it.isNotEmpty() && !RouteParams.isReserved(it) }

    private companion object {
        const val MAX_LENGTH = 2048
    }
}
