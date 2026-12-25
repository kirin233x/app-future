package com.carai.app.core.web

import com.carai.app.core.time.FixedClock
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebBridgeTest {
    private val scripts = mutableListOf<String>()
    private val called = mutableListOf<String>()
    private val dark = MutableStateFlow(false)
    private val clock = FixedClock(Instant.fromEpochMilliseconds(0))

    private val api = WebApi(
        WebPolicy {
            listOf(
                WebSite("自家", listOf("good.com"), WebScopes.ALL),
                WebSite("封禁", listOf("bad.com"), blocked = true),
                WebSite("其他"),
            )
        },
    ).apply {
        registerScenes(WebScene("scan", setOf(WebScopes.BASIC)))
        register(object : WebModule {
            override val methods = listOf(
                WebMethod("ui.toast", WebScopes.BASIC, "") { called += "toast:${it.params.str("text")}" },
                WebMethod("account.profile", WebScopes.ACCOUNT, "") { called += "profile"; mapOf("name" to "车主") },
                WebMethod("fail.app", WebScopes.BASIC, "") { AppResult.Failure(AppError.Validation("不行")) },
                WebMethod("fail.crash", WebScopes.BASIC, "") { error("内部细节 secret") },
            )
            override val topics = listOf(WebTopic("theme", WebScopes.BASIC, "") { dark })
        })
    }

    private val page = object : WebPageHost {
        override fun toast(text: String) = Unit
        override suspend fun confirm(title: String, message: String) = true
        override fun close(result: Any?) = Unit
        override fun setTitle(title: String) = Unit
        override fun reload() = Unit
        override fun setLeaveHint(message: String) = Unit
    }

    private fun TestScope.bridge(scene: String = "") =
        WebBridge(api, api.sceneOf(scene), page, CoroutineScope(UnconfinedTestDispatcher(testScheduler)), clock) { scripts += it }

    private fun token() = Regex("T=\"([^\"]+)\"").find(scripts.last { "window.carai={" in it })!!.groupValues[1]

    private fun WebBridge.call(method: String, params: String = "{}", token: String = token()) {
        onMessage("""{"token":"$token","id":"1","method":"$method","params":$params}""")
    }

    @Test
    fun trustedSiteGetsMoreMethodsThanOthers() = runTest {
        val b = bridge()
        b.onPage("https://h5.good.com/a?x=1")
        assertTrue("account.profile" in scripts.last())
        b.call("account.profile")
        assertEquals(listOf("profile"), called)
        assertTrue("车主" in scripts.last() && "https://h5.good.com" in scripts.last())

        b.onPage("https://other.com/")
        assertFalse("account.profile" in scripts.last())
        b.call("account.profile")
        assertEquals(1, called.size, "其他网站不能调用")
        assertTrue("not_available" in scripts.last())
        b.call("ui.toast", """{"text":"hi"}""")
        assertEquals("toast:hi", called.last())
    }

    /** 联调时要能看出是名字写错了还是没权限；网页自己看不到区别 */
    @Test
    fun callsAreRecordedWithoutParams() = runTest {
        val b = bridge("scan")
        b.onPage("https://good.com")
        b.call("ui.toast", """{"text":"秘密"}""")
        b.call("account.profile")
        assertTrue("没有权限，" !in scripts.last())
        b.call("no.such")
        b.call("events.subscribe", """{"topic":"theme"}""")
        val log = api.calls.records.value.reversed()
        assertEquals(listOf("ui.toast" to "ok", "account.profile" to "not_available", "no.such" to "not_available", "events.subscribe theme" to "ok"), log.map { it.method to it.code })
        assertEquals(listOf("", "没有权限，需要 account", "没有登记这个名字", ""), log.map { it.detail })
        assertEquals("scan", log.first().scene)
        assertTrue("秘密" !in log.toString())
    }

    @Test
    fun sceneNarrowsPermissions() = runTest {
        val b = bridge("scan")
        b.onPage("https://good.com")
        b.call("account.profile")
        assertTrue(called.isEmpty())
        assertEquals(setOf(WebScopes.BASIC), api.sceneOf("没登记过").scopes, "写错入口名时按最严格处理")
    }

    @Test
    fun callsWithoutValidTokenAreIgnored() = runTest {
        val b = bridge()
        b.onPage("https://good.com")
        val old = token()
        val before = scripts.size
        // iframe 能拿到 CarAI.postMessage，但读不到凭证
        b.onMessage("""{"id":"1","method":"account.profile","params":{}}""")
        b.call("account.profile", token = "guess")
        listOf("", "[]", "null", "{", "\"x\"").forEach(b::onMessage)
        // 页面已经跳到别的网站，旧页面的凭证不能再用
        b.onPage("https://other.com")
        b.call("account.profile", token = old)
        assertTrue(called.isEmpty())
        assertEquals(before + 1, scripts.size)
    }

    @Test
    fun errorsDoNotLeakInternals() = runTest {
        val b = bridge()
        b.onPage("https://good.com")
        b.call("fail.app")
        assertTrue("不行" in scripts.last() && "validation" in scripts.last())
        b.call("fail.crash")
        assertFalse("secret" in scripts.last())
        b.call("ui.toast")
        assertTrue("invalid_params" in scripts.last())
    }

    @Test
    fun topicsPushUntilUnsubscribedOrNavigated() = runTest {
        val b = bridge()
        b.onPage("https://good.com")
        b.call("events.subscribe", """{"topic":"theme"}""")
        fun events() = scripts.count { "__event(" in it }
        assertEquals(1, events(), "订阅后先收到当前值")
        dark.value = true
        assertEquals(2, events())
        b.call("events.unsubscribe", """{"topic":"theme"}""")
        dark.value = false
        assertEquals(2, events())
        b.call("events.subscribe", """{"topic":"theme"}""")
        b.onPage("https://other.com")
        dark.value = true
        assertEquals(3, events(), "跳到别的网站后停止推送")
    }

    @Test
    fun interceptorsRewriteBlockAndReject() = runTest {
        api.addOpenInterceptor { url, _, _ -> if (url.startsWith("http://")) WebOpenDecision.Rewrite("https://" + url.drop(7)) else WebOpenDecision.Proceed }
        assertEquals("https://a.com", assertIs<WebOpenDecision.Rewrite>(api.prepare("http://a.com", WebApi.DEFAULT)).url)
        assertIs<WebOpenDecision.Block>(api.prepare("http://x.bad.com", WebApi.DEFAULT))

        api.addCallInterceptor { if (it.method == "ui.toast") AppError.Validation("禁用") else null }
        val b = bridge()
        b.onPage("https://good.com")
        b.call("ui.toast", """{"text":"x"}""")
        assertTrue(called.isEmpty() && "禁用" in scripts.last())
    }

    @Test
    fun builtInHtmlUsesItsOwnSite() = runTest {
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val b = WebBridge(api, WebApi.DEFAULT, page, scope, clock, WebSite("内置", scopes = WebScopes.ALL)) { scripts += it }
        b.onPage("about:blank")
        b.call("account.profile")
        assertEquals(listOf("profile"), called)
        // 从内置页面点出去之后按对方的域名算
        b.onPage("https://other.com")
        b.call("account.profile")
        assertEquals(1, called.size)
    }

    @Test
    fun limitsCallRate() = runTest {
        val b = bridge()
        b.onPage("https://good.com")
        repeat(60) { b.call("ui.toast", """{"text":"x"}""") }
        assertEquals(50, called.size)
        clock.advanceMillis(1000)
        b.call("ui.toast", """{"text":"x"}""")
        assertEquals(51, called.size)
    }

    @Test
    fun extendedApiDoesNotAffectGlobal() {
        val local = api.extend(object : WebModule {
            override val methods = listOf(WebMethod("page.only", WebScopes.BASIC, "") { })
        })
        assertTrue(local.allMethods.any { it.name == "page.only" } && local.allMethods.any { it.name == "ui.toast" })
        assertTrue(api.allMethods.none { it.name == "page.only" })
    }

    @Test
    fun originMatchesBrowser() {
        assertEquals("https://a.com", WebPolicy.originOf("HTTPS://A.com:443/x"))
        assertEquals("https://a.com:8443", WebPolicy.originOf("https://u:p@a.com:8443/x#y"))
        assertEquals("https://evil.com", WebPolicy.originOf("https://evil.com\\@good.com/"))
        assertNull(WebPolicy.originOf("about:blank"))
        assertNull(WebPolicy.originOf("carai://home"))
    }

    @Test
    fun scriptCannotBreakOutOfHtml() {
        val s = WebSdk.install("https://a.com", "t\"</script>", listOf("ui.toast"))
        assertFalse("</script>" in s)
        assertTrue(s.startsWith("(function(){") && s.endsWith("})();"))
    }
}
