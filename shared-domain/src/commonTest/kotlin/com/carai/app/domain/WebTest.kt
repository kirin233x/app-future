package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.result.getOrNull
import com.carai.app.core.web.WebOpenDecision
import com.carai.app.core.web.WebScopes
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.web.WebScenes
import com.carai.app.domain.web.appendQuery
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WebTest {
    private val graph = AppGraph(CoreGraph.forTest(), AppConfig(useMockApi = true))
    private val web = graph.web

    private fun open(url: String) = web.prepare(url, WebScenes.ACTIVITY)

    @Test
    fun openRules() {
        assertEquals("https://h5.example.com/a?x=1&from=app#top", assertIs<WebOpenDecision.Rewrite>(open("https://h5.example.com/a?x=1#top")).url)
        assertEquals("https://news.com/", assertIs<WebOpenDecision.Rewrite>(open("http://news.com/")).url)
        listOf("javascript:alert(1)", "file:///etc", "carai://home", "", "ftp://a").forEach { assertIs<WebOpenDecision.Block>(open(it), it) }
    }

    @Test
    fun appendQueryKeepsExisting() {
        assertEquals("https://a.com?from=x", appendQuery("https://a.com?from=x", mapOf("from" to "app")))
        assertEquals("https://a.com?from=app", appendQuery("https://a.com?", mapOf("from" to "app")))
    }

    @Test
    fun onlyOwnSiteCanReachAccountAndVehicle() {
        val own = web.policy.siteOf("https://h5.example.com/")
        val other = web.policy.siteOf("https://h5.example.com.evil.com/")
        assertTrue(WebScopes.ACCOUNT in web.scopesOf(own, WebScenes.ACTIVITY))
        assertFalse(WebScopes.ACCOUNT in web.scopesOf(own, WebScenes.SCAN), "扫码打开的不给登录态")
        assertEquals(setOf(WebScopes.BASIC), web.scopesOf(other, WebScenes.ACTIVITY))
    }

    @Test
    fun ticketNeedsLogin() = runTest {
        val webTicketRepository = graph.webTicketRepository
        assertEquals(null, webTicketRepository.create("https://h5.example.com").getOrNull())
        graph.login("13812345678", MockApi.MOCK_SMS_CODE)
        assertNotNull(webTicketRepository.create("https://h5.example.com").getOrNull())
    }
}
