// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRShareModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object ShareSamples {
    const val CHANNELS_PARAMS = """{}"""
    const val CHANNELS = """{"ok": true, "channels": ["system", "wechat"]}"""
    const val SHARE_PARAMS = """{"channel": "wechat", "type": "link", "image": "https://example.com/a.jpg", "title": "标题", "description": "说明", "url": "https://example.com"}"""
    const val SHARE = """{"ok": true}"""

    fun channel() = FakeNativeChannel()
        .onAsync("KRShareModule.channels") { _, emit -> emit(CHANNELS) }
        .onAsync("KRShareModule.share") { _, emit -> emit(SHARE) }
}
