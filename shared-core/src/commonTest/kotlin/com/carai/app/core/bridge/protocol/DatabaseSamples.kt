// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRDatabaseModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object DatabaseSamples {
    const val QUERY_PARAMS = """{"db": "app", "sql": "SELECT id FROM t WHERE n > ?", "args": [1]}"""
    const val QUERY = """{"ok": true, "rows": [{"id": "a", "n": 2}]}"""
    const val BATCH_PARAMS = """{"db": "app", "statements": [{"sql": "DELETE FROM t WHERE id = ?", "args": ["a"]}]}"""
    const val BATCH = """{"ok": true}"""

    fun channel() = FakeNativeChannel()
        .onAsync("KRDatabaseModule.query") { _, emit -> emit(QUERY) }
        .onAsync("KRDatabaseModule.batch") { _, emit -> emit(BATCH) }
}
