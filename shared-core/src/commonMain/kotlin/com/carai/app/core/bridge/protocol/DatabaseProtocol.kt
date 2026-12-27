// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRDatabaseModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.NativeResult
import com.carai.app.core.bridge.await
import com.carai.app.core.bridge.nativeArgs
import com.carai.app.core.bridge.nativeMap
import kotlinx.serialization.json.JsonArray

internal object DatabaseProtocol {
    const val MODULE = "KRDatabaseModule"
    const val VERSION = 1

    suspend fun query(native: NativeChannel, db: String, sql: String, args: List<Any?>): Query {
        val r = native.await(MODULE, "query", nativeArgs("db" to db, "sql" to sql, "args" to args))
        if (!r.ok) throw NativeException(r.code, r.message)
        return Query(r)
    }

    class Query(r: NativeResult) {
        val rows: JsonArray = r.arrayField("rows")  // 每行是 `{列名: 值}`
    }

    object QueryErrors {
        const val SQL = "sql"  // 语句或参数有错
    }

    /** 一个事务，失败整体回滚 */
    suspend fun batch(native: NativeChannel, db: String, statements: List<BatchStatement>): Unit {
        val r = native.await(MODULE, "batch", nativeArgs("db" to db, "statements" to statements.map { it.toMap() }))
        if (!r.ok) throw NativeException(r.code, r.message)
    }

    class BatchStatement(val sql: String, val args: List<Any?>) {
        fun toMap() = nativeMap("sql" to sql, "args" to args)
    }

    object BatchErrors {
        const val SQL = "sql"  // 语句或参数有错
    }
}
