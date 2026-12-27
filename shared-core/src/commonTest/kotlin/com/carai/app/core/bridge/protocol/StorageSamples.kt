// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRStorageModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object StorageSamples {
    const val USAGE_PARAMS = """{"dirs": ["/data/a"]}"""
    const val USAGE = """{"ok": true, "image": 1, "web": 2, "dirs": [3], "app": 5000000000, "free": 6, "total": 7}"""
    const val CLEAN_PARAMS = """{"dirs": ["/data/a"], "olderThanMs": 0, "image": true, "web": true}"""
    const val CLEAN = """{"ok": true}"""

    fun channel() = FakeNativeChannel()
        .onAsync("KRStorageModule.usage") { _, emit -> emit(USAGE) }
        .onAsync("KRStorageModule.clean") { _, emit -> emit(CLEAN) }
}
