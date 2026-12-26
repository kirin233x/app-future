package com.carai.app.core

import com.carai.app.core.bridge.FakeNativeChannel
import com.carai.app.core.bridge.NativeShareService
import com.carai.app.core.bridge.parseNativeObject
import com.carai.app.core.json.asString
import com.carai.app.core.media.FakeMediaPicker
import com.carai.app.core.platform.FakeSystemService
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.share.FakeShareService
import com.carai.app.core.share.ShareChannel
import com.carai.app.core.share.ShareContent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ShareTest {
    private val link = ShareContent.Link("https://a.com/1", "标题", "说明", "https://a.com/1.jpg")
    private val service = FakeShareService()
    private val system = FakeSystemService()
    private val picker = FakeMediaPicker()
    private val share = CoreGraph.forTest(shareService = service, systemService = system, mediaPicker = picker).share

    @Test
    fun onlyUsableChannelsAreOffered() = runTest {
        assertEquals(listOf(ShareChannel.COPY_LINK, ShareChannel.SYSTEM), share.channels(link))
        assertEquals(listOf(ShareChannel.SAVE_IMAGE, ShareChannel.SYSTEM), share.channels(ShareContent.Image("/a.png")))
        service.connected += ShareChannel.WECHAT
        share.imHandler = { AppResult.Success(Unit) }
        assertEquals(listOf(ShareChannel.WECHAT, ShareChannel.IM, ShareChannel.COPY_LINK, ShareChannel.SYSTEM), share.channels(link))
    }

    @Test
    fun builtInChannelsNeedNoSdk() = runTest {
        share.share(ShareChannel.COPY_LINK, link)
        assertEquals("https://a.com/1", system.clipboard)
        share.share(ShareChannel.SAVE_IMAGE, ShareContent.Image("/a.png"))
        assertEquals(listOf("/a.png"), picker.saved)
        assertTrue(service.shared.isEmpty())
    }

    @Test
    fun missingSdkIsReportedAsUnsupported() = runTest {
        listOf(ShareChannel.WECHAT, ShareChannel.DOUYIN, ShareChannel.IM).forEach {
            assertEquals("unsupported", assertIs<AppError.Platform>(share.share(it, link).errorOrNull()).code)
        }
    }

    @Test
    fun protocol() = runTest {
        var reply = """{"ok":true}"""
        val channel = FakeNativeChannel()
            .onAsync("KRShareModule.channels") { _, emit -> emit("""{"ok":true,"channels":["system","wechat","新渠道"]}""") }
            .onAsync("KRShareModule.share") { _, emit -> emit(reply) }
        val native = NativeShareService(channel)
        assertEquals(setOf(ShareChannel.SYSTEM, ShareChannel.WECHAT), native.channels())
        assertIs<AppResult.Success<*>>(native.share(ShareChannel.WECHAT, link))
        val sent = parseNativeObject(channel.callsOf("KRShareModule", "share").single().params)
        assertEquals(listOf("wechat", "link", "https://a.com/1", "https://a.com/1.jpg"), listOf("channel", "type", "url", "image").map { sent[it].asString() })
        reply = """{"ok":false,"code":"cancelled"}"""
        assertIs<AppError.Cancelled>(native.share(ShareChannel.WECHAT, link).errorOrNull())
    }
}
