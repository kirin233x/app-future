package com.carai.app.core

import com.carai.app.core.router.DeepLinks
import com.carai.app.core.router.LinkTarget
import com.carai.app.core.router.RouteMeta
import kotlin.test.Test
import kotlin.test.assertEquals

class DeepLinksTest {
    private val routes = listOf(
        RouteMeta("post_detail", links = listOf("/post/:id", "p/:id")),
        RouteMeta("post_new", links = listOf("/post/new")),
        RouteMeta("booking", links = listOf("/service/booking/:type")),
        RouteMeta("native/profile"),
        RouteMeta("home", links = listOf("/")),
    )
    private val links = DeepLinks("carai") { routes }.apply { hosts = setOf("app.example.com") }

    private fun page(url: String): Pair<String, Map<String, Any?>>? = (links.resolve(url) as? LinkTarget.Page)?.request?.let { it.page to it.params }

    @Test
    fun schemeByNameAndPath() {
        assertEquals("post_detail" to mapOf<String, Any?>("id" to "1", "name" to "车 &1"), page("carai://post_detail?id=1&name=%E8%BD%A6+%261"))
        assertEquals("post_detail" to mapOf<String, Any?>("id" to "12"), page("CarAI://Post_Detail/?id=12"))
        assertEquals("post_detail" to mapOf<String, Any?>("id" to "12"), page("carai://post/12"))
        assertEquals("native/profile", page("carai://native/profile")?.first)
        assertEquals(LinkTarget.Wake, links.resolve("carai://"))
        assertEquals(LinkTarget.Unknown, links.resolve("carai://nope?id=1"))
    }

    @Test
    fun httpsByPathRules() {
        assertEquals("post_detail" to mapOf<String, Any?>("id" to "Ab1", "from" to "wx"), page("https://APP.example.com:443//Post///Ab1/?from=wx#comments"))
        assertEquals("post_new", page("https://app.example.com/post/new")?.first, "固定段优先于参数段")
        assertEquals("booking" to mapOf<String, Any?>("type" to "a/b+c"), page("https://app.example.com/service/booking/a%2Fb+c?type=x"), "path 参数优先于同名 query")
        assertEquals("home", page("https://app.example.com")?.first)
        assertEquals(LinkTarget.Unknown, links.resolve("https://app.example.com/post"))
        assertEquals(LinkTarget.Unknown, links.resolve("https://app.example.com/post/1/2"))
    }

    @Test
    fun hostileInput() {
        listOf(
            "https://app.example.com@evil.com/post/1", "https://evil.com/post/1", "https://app.example.com.evil.com/post/1",
            "http://app.example.com/post/1", "https://app.example.com:8443/post/1", "javascript:alert(1)", "javascript://app.example.com/post/1",
            "", "://post/1", "carai:post", "carai://post_detail?id=" + "x".repeat(3000),
        ).forEach { assertEquals(LinkTarget.NotOurs, links.resolve(it), it) }
        assertEquals(LinkTarget.NotOurs, links.resolve("carai://po\u0000st/1"))
        assertEquals(LinkTarget.Unknown, links.resolve("https://app.example.com/post/../1"))
        assertEquals(LinkTarget.Unknown, links.resolve("https://app.example.com/post/%2e%2e"))
        assertEquals(
            "post_detail" to mapOf<String, Any?>("id" to "1"),
            page("carai://post_detail?id=1&_source=push&_replace=1&redirect=debug&redirectParams=%7B%7D&%5Fx=1&=2&flag"),
        )
    }
}
