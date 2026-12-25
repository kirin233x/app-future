package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.bridge.NativeParams
import com.carai.app.core.media.FakeMediaPicker
import com.carai.app.core.media.PickedImage
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.web.WebCall
import com.carai.app.core.web.WebOpenDecision
import com.carai.app.core.web.WebPageHost
import com.carai.app.core.web.WebScopes
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.web.WebScenes
import com.carai.app.domain.web.appendQuery
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class WebTest {
    private val graph = AppGraph(CoreGraph.forTest(), AppConfig(useMockApi = true))
    private val web = graph.web

    private fun open(url: String) = web.prepare(url, WebScenes.ACTIVITY)

    /** `docs/web-sdk/` 给网页同事用的声明和模拟脚本按这份清单写：这里失败时，两个文件和清单一起改 */
    @Test
    fun webSdkFilesCoverAllMethods() {
        val methods = listOf(
            "app.info", "app.openPage", "app.track",
            "ui.toast", "ui.confirm",
            "page.close", "page.setTitle", "page.confirmLeave", "page.open",
            "system.share", "system.copy", "system.vibrate",
            "device.location", "device.scan", "device.dial",
            "account.profile", "account.login", "account.ticket",
            "media.uploadImages",
            "vehicle.current", "vehicle.status",
        )
        assertEquals(methods.sorted(), graph.web.allMethods.map { it.name }.sorted(), "同时更新 docs/web-sdk/carai.d.ts 和 carai-mock.js")
        assertEquals(listOf("foreground", "language", "network", "session", "theme"), graph.web.allTopics.map { it.name }.sorted(), "同时更新 docs/web-sdk/carai.d.ts 和 carai-mock.js")
    }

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

    @Test
    fun webCanAskBeforeLeaving() = runTest {
        val hints = mutableListOf<String>()
        val host = object : WebPageHost {
            override fun toast(text: String) = Unit
            override suspend fun confirm(title: String, message: String) = true
            override fun close(result: Any?) = Unit
            override fun setTitle(title: String) = Unit
            override fun reload() = Unit
            override fun setLeaveHint(message: String) { hints += message }
        }
        val method = graph.web.allMethods.first { it.name == "page.confirmLeave" }
        suspend fun call(message: String?) = method.handler(
            WebCall(method.name, NativeParams(buildJsonObject { message?.let { put("message", it) } }), "https://a.com", graph.web.policy.siteOf("https://a.com"), WebScenes.ACTIVITY, host),
        )
        call("报名信息还没提交"); call("长".repeat(500)); call(""); call(null)
        assertEquals(listOf("报名信息还没提交", "长".repeat(80), "", ""), hints)
    }

    @Test
    fun webUploadReturnsUrlsOnly() = runTest {
        val picker = FakeMediaPicker(images = List(12) { PickedImage("/tmp/$it.jpg", 100, 100, 1) })
        val g = AppGraph(CoreGraph.forTest(mediaPicker = picker), AppConfig(useMockApi = true))
        val method = g.web.allMethods.single { it.name == "media.uploadImages" }
        assertEquals(WebScopes.ACCOUNT, method.scope)
        val host = object : WebPageHost {
            override fun toast(text: String) = Unit
            override suspend fun confirm(title: String, message: String) = true
            override fun close(result: Any?) = Unit
            override fun setTitle(title: String) = Unit
            override fun reload() = Unit
            override fun setLeaveHint(message: String) = Unit
        }
        suspend fun call(count: Int) = method.handler(
            WebCall(method.name, NativeParams(buildJsonObject { put("count", count) }), "https://h5.example.com", g.web.policy.siteOf("https://h5.example.com/"), WebScenes.ACTIVITY, host),
        ) as AppResult<*>

        assertIs<AppError.Unauthorized>(call(1).errorOrNull())
        assertEquals(null, picker.lastOptions, "没登录时不能弹相册")
        g.login("13812345678", MockApi.MOCK_SMS_CODE)
        val urls = assertIs<List<*>>(call(20).getOrNull())
        assertEquals(9, urls.toSet().size)
        assertTrue(urls.all { it.toString().startsWith("https://") }, "不能把本地路径交给网页")
        picker.cancel = true
        assertIs<AppError.Cancelled>(call(1).errorOrNull())
    }
}
