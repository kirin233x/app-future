// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRSystemModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object SystemSamples {
    const val SET_STATUS_BAR_STYLE_PARAMS = """{"darkContent": true}"""
    const val OPEN_APP_SETTINGS_PARAMS = """{}"""
    const val COPY_TO_CLIPBOARD_PARAMS = """{"text": "hi"}"""
    const val NAVIGATE_PARAMS = """{"op": "push", "seq": 3, "id": "e1", "page": "native/profile", "params": {"id": 1}, "transition": "slide", "delta": 1, "from": "e0", "target": "e0"}"""
    const val LOG_PARAMS = """{"level": "info", "tag": "App", "message": "hi"}"""
    const val DIAL_PARAMS = """{"phone": "10086"}"""
    const val SET_KEEP_SCREEN_ON_PARAMS = """{"on": true}"""
    const val SET_SECURE_SCREEN_PARAMS = """{"on": true}"""
    const val SET_BRIGHTNESS_PARAMS = """{"value": 0.5}"""
    const val SET_ORIENTATION_PARAMS = """{"orientation": "auto"}"""
    const val VIBRATE_PARAMS = """{"type": "success"}"""
    const val OPEN_URL_PARAMS = """{"url": "https://example.com"}"""
    const val OPEN_URL = """{"ok": true, "opened": true}"""
    const val CAN_OPEN_URL_PARAMS = """{"url": "https://example.com"}"""
    const val CAN_OPEN_URL = """{"ok": true, "can": true}"""
    const val NETWORK_TYPE_PARAMS = """{}"""
    const val NETWORK_TYPE = """{"ok": true, "type": "wifi"}"""
    const val INIT_SDK_PARAMS = """{"id": "web_engine"}"""
    const val INIT_SDK = """{"ok": true}"""
    const val SET_SHORTCUTS_PARAMS = """{"items": [{"id": "s1", "title": "回家", "link": "carai://home"}]}"""
    const val SET_SHORTCUTS = """{"ok": true}"""
    const val CAN_PIN_SHORTCUT_PARAMS = """{}"""
    const val CAN_PIN_SHORTCUT = """{"ok": true, "can": true}"""
    const val PIN_SHORTCUT_PARAMS = """{"id": "s1", "title": "回家", "link": "carai://home"}"""
    const val PIN_SHORTCUT = """{"ok": true}"""
    const val OBSERVE_PARAMS = """{}"""
    const val OBSERVE_CHANGED = """{"event": "progress", "network": "wifi", "dark": "1", "language": "zh-Hans-CN", "fontScale": "1.15", "reduceMotion": "0", "screenReader": "1", "foreground": "1", "memory": "low"}"""
    const val CANCEL_OBSERVE_PARAMS = """{}"""

    fun channel() = FakeNativeChannel()
        .onAsync("KRSystemModule.openUrl") { _, emit -> emit(OPEN_URL) }
        .onAsync("KRSystemModule.canOpenUrl") { _, emit -> emit(CAN_OPEN_URL) }
        .onAsync("KRSystemModule.networkType") { _, emit -> emit(NETWORK_TYPE) }
        .onAsync("KRSystemModule.initSdk") { _, emit -> emit(INIT_SDK) }
        .onAsync("KRSystemModule.setShortcuts") { _, emit -> emit(SET_SHORTCUTS) }
        .onAsync("KRSystemModule.canPinShortcut") { _, emit -> emit(CAN_PIN_SHORTCUT) }
        .onAsync("KRSystemModule.pinShortcut") { _, emit -> emit(PIN_SHORTCUT) }
        .onAsync("KRSystemModule.observe") { _, emit -> emit(OBSERVE_CHANGED) }
}
