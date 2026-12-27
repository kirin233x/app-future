// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRPermissionModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object PermissionSamples {
    const val STATUS_PARAMS = """{"permission": "camera"}"""
    const val STATUS = """{"ok": true, "status": "granted"}"""
    const val REQUEST_PARAMS = """{"permission": "camera"}"""
    const val REQUEST = """{"ok": true, "status": "granted"}"""
    const val OPEN_SETTINGS_PARAMS = """{}"""

    fun channel() = FakeNativeChannel()
        .onAsync("KRPermissionModule.status") { _, emit -> emit(STATUS) }
        .onAsync("KRPermissionModule.request") { _, emit -> emit(REQUEST) }
}
