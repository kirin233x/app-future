package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.Url
import com.carai.app.core.result.getOrNull
import com.carai.app.core.router.AppRouter
import com.carai.app.core.router.LinkSource
import com.carai.app.core.router.RecordingNavigator
import com.carai.app.core.router.RouteMeta
import com.carai.app.core.router.RouteParams
import com.carai.app.core.router.RouteRequest
import com.carai.app.core.router.RouteTransition
import com.carai.app.core.scan.FakeCodeScanner
import com.carai.app.core.scan.ScanContent
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.router.GuardPages
import com.carai.app.domain.router.LoginRequired
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ScanSchemesTest {
    private val nav = RecordingNavigator()
    private fun attachedRouter(scheme: String = "carai") = AppRouter(nav, scheme = scheme).also { nav.attach(it) }

    @Test
    fun scanningAProductKeepsTheOriginalUntilDispatched() = runTest {
        val code = "CarAI-Product://p1"
        val core = CoreGraph.forTest(navigator = nav, codeScanner = FakeCodeScanner(" $code "))
        val graph = AppGraph(core, AppConfig())
        core.router.register(RouteMeta("product_detail", exported = true, links = listOf("/product/:id")))
        nav.attach(core.router)
        graph.onAppStart(GuardPages("login", "agreement", "bind"))
        graph.agreements.accept(Agreements.PRIVACY)

        val link = assertIs<ScanContent.Link>(core.scanner.scan().getOrNull())
        assertEquals(code, link.raw)
        assertTrue(nav.commands.isEmpty(), "只取码的调用方不能触发跳转")
        assertTrue(core.router.openUrl(link.raw, LinkSource.SCAN))
        val request = nav.opened.single()
        assertEquals("product_detail", request.page)
        assertEquals("p1", request.params["id"])
        assertEquals("scan", request.params[RouteParams.SOURCE])

        for (id in listOf("p1?redirect=login", "../p1", "p1%2Fp2", "p1#x", "a".repeat(65))) {
            assertFalse(core.router.openUrl("carai-product://$id", LinkSource.SCAN))
        }
        assertEquals(1, nav.commands.size)
    }

    @Test
    fun matchesOnlyTheExactSchemeAndOnlyForScans() {
        val router = attachedRouter(scheme = "demo")
        router.register(RouteMeta("ticket", exported = true), RouteMeta("event", exported = true))
        router.scanSchemes.register("ticket") { "event" }
        val received = mutableListOf<String>()
        router.scanSchemes.register("Ticket+V2.a-b") {
            received += it
            "ticket?value=${Url.encode(it)}&_source=push&%5Ftrace=x&redirect=login"
        }
        val payload = "Zone/A%20B?code=X+y&seat=9#Entry"
        val code = "TICKET+v2.A-B://$payload"
        for (source in LinkSource.entries.filterNot { it == LinkSource.SCAN }) {
            assertFalse(router.openUrl(code, source))
        }
        assertFalse(router.openUrl("ticket+v2.a-b-extra://a", LinkSource.SCAN))
        assertTrue(router.openUrl(code, LinkSource.SCAN))
        assertEquals(listOf(payload), received)
        assertEquals(mapOf<String, Any?>("value" to payload, RouteParams.SOURCE to "scan"), nav.opened.single().params)
        assertTrue(router.openUrl("ticket://A", LinkSource.SCAN))
        assertEquals(listOf("ticket", "event"), nav.opened.map { it.page })
    }

    @Test
    fun registrationRejectsConflictsAndIsScopedToTheRouter() {
        val router = attachedRouter()
        router.register(RouteMeta("first", exported = true))
        router.scanSchemes.register("ticket") { "first" }
        for (name in listOf("TICKET", "CarAI", "HTTP", "https", "javascript", "file", "intent", "", "1abc", "bad_name", "qr://", " qr")) {
            assertFailsWith<IllegalArgumentException>(name) { router.scanSchemes.register(name) { null } }
        }
        assertTrue(router.openUrl("ticket://a", LinkSource.SCAN))
        assertEquals("first", nav.opened.single().page)
        val other = AppRouter(RecordingNavigator(), scheme = "demo")
        assertFalse(other.openUrl("ticket://a", LinkSource.SCAN))
        assertFailsWith<IllegalArgumentException> { other.scanSchemes.register("DEMO") { null } }
        other.scanSchemes.register("ticket") { "second" }
    }

    @Test
    fun malformedCodesNeverReachTheHandler() {
        val router = attachedRouter()
        var calls = 0
        router.scanSchemes.register("qr") {
            calls++
            "home"
        }
        for (code in listOf("qr:123", "qr://", "qr://  ", "qr://x\ny", "qr://a\u0000b", "qr://" + "a".repeat(2044))) {
            assertFalse(router.openUrl(code, LinkSource.SCAN))
        }
        assertEquals(0, calls)
    }

    @Test
    fun invalidTargetsAndExceptionsDoNotNavigateOrLogThePayload() {
        val core = CoreGraph.forTest(navigator = nav)
        val router = core.router
        nav.attach(router)
        router.register(RouteMeta("ticket", exported = true))
        router.scanSchemes.register("qr") { it }
        router.scanSchemes.register("reject") { null }
        router.scanSchemes.register("broken") { error(it) }
        router.scanSchemes.register("cancel") { throw CancellationException() }
        for (target in listOf("/", "?id=1", "#x", "//ticket", "https://example.com", "qr://ticket", "carai://ticket", "missing/privateValue")) {
            assertFalse(router.openUrl("qr://$target", LinkSource.SCAN))
        }
        assertFalse(router.openUrl("reject://ticket", LinkSource.SCAN))
        assertFalse(router.openUrl("broken://privateValue", LinkSource.SCAN))
        assertFailsWith<CancellationException> { router.openUrl("cancel://ticket", LinkSource.SCAN) }
        assertTrue(nav.commands.isEmpty())
        assertFalse(core.memoryLog.dump().contains("privateValue"))
    }

    @Test
    fun coldStartDispatchesOnceAndChecksLoginBeforeOpening() {
        val router = AppRouter(nav)
        var loggedIn = false
        var calls = 0
        router.register(RouteMeta("login"), RouteMeta("ticket", requires = setOf(LoginRequired), exported = true))
        router.requirements.rule<LoginRequired> { if (loggedIn) null else RouteRequest("login") }
        router.scanSchemes.register("pass") {
            calls++
            "ticket?id=$it"
        }
        assertTrue(router.openUrl("pass://A1", LinkSource.SCAN))
        assertTrue(nav.commands.isEmpty())
        nav.attach(router)
        val login = nav.opened.single()
        assertEquals("login", login.page)
        assertEquals(RouteTransition.NONE, login.transition)
        loggedIn = true
        router.finishAndResume { login.params[it]?.toString() }
        assertEquals(listOf("home", "ticket"), nav.host.entries.map { it.page })
        assertEquals("A1", nav.opened.last().params["id"])
        assertEquals("scan", nav.opened.last().params[RouteParams.SOURCE])
        assertEquals(1, calls)
    }

    @Test
    fun registeredSchemesCannotExposeInternalPages() {
        val router = attachedRouter()
        router.register(RouteMeta("private"), RouteMeta("not_found"))
        router.notFoundPage = "not_found"
        router.scanSchemes.register("qr") { "private" }
        assertTrue(router.openUrl("qr://A1", LinkSource.SCAN))
        assertEquals("not_found", nav.opened.single().page)
    }

    @Test
    fun ordinaryAppLinksAndWebFallbackStillWork() {
        val router = attachedRouter()
        router.register(RouteMeta("ticket", exported = true, links = listOf("/pass/:id")))
        router.links.hosts = setOf("app.example.com")
        router.scanSchemes.register("pass") { null }
        assertTrue(router.openUrl("carai://ticket?id=A", LinkSource.SCAN))
        assertTrue(router.openUrl("https://app.example.com/pass/B", LinkSource.SCAN))
        assertFalse(router.openUrl("https://other.example.com/pass/C", LinkSource.SCAN))
        assertFalse(router.openUrl("http://app.example.com/pass/D", LinkSource.SCAN))
        assertFalse(router.openUrl("unknown://ticket", LinkSource.SCAN))
        assertEquals(listOf("A", "B"), nav.opened.map { it.params["id"] })
    }
}
