package com.carai.app.core

import com.carai.app.core.biometric.DeviceKeyErrors
import com.carai.app.core.bridge.FakeNativeChannel
import com.carai.app.core.bridge.NativeDeviceKeyService
import com.carai.app.core.bridge.NativeHomeWidgetService
import com.carai.app.core.bridge.parseNativeObject
import com.carai.app.core.json.asString
import com.carai.app.core.result.AppError
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.widget.HomeWidgetContent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** 设备密钥、桌面小组件和原生之间的协议，见 docs/modules/bridge.md */
class NativeProtocolTest {
    @Test
    fun deviceKey() = runTest {
        var signed = """{"ok":true,"signature":"c2ln"}"""
        val channel = FakeNativeChannel()
            .onAsync("KRDeviceKeyModule.create") { _, emit -> emit("""{"ok":true,"publicKey":"cHVi"}""") }
            .onAsync("KRDeviceKeyModule.sign") { _, emit -> emit(signed) }
        val keys = NativeDeviceKeyService(channel)
        assertEquals("cHVi", keys.create("a").getOrNull())
        assertEquals("c2ln", keys.sign("a", "内容", "验证身份").getOrNull())
        val sent = parseNativeObject(channel.callsOf("KRDeviceKeyModule", "sign").single().params)
        assertEquals(listOf("a", "内容", "验证身份"), listOf("alias", "data", "reason").map { sent[it].asString() })
        signed = """{"ok":false,"code":"cancelled","message":""}"""
        assertIs<AppError.Cancelled>(keys.sign("a", "x", "y").errorOrNull())
        signed = """{"ok":false,"code":"key_lost","message":""}"""
        assertEquals(DeviceKeyErrors.KEY_LOST, assertIs<AppError.Platform>(keys.sign("a", "x", "y").errorOrNull()).code)
    }

    @Test
    fun homeWidget() {
        val channel = FakeNativeChannel()
        NativeHomeWidgetService(channel).update("vehicle", HomeWidgetContent(title = "我的座驾", progress = 72, link = "carai://home"))
        val sent = parseNativeObject(channel.callsOf("KRWidgetModule", "update").single().params)
        // iOS 的小组件要求每个字段都有
        assertEquals(setOf("id", "title", "value", "unit", "progress", "progressText", "status", "footer", "hint", "link"), sent.keys)
        assertEquals("72", sent["progress"].asString())
    }
}
