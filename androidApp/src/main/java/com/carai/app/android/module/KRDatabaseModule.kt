package com.carai.app.android.module

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteCursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteProgram
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/** 数据库 Module（系统 SQLite，异步单次）。协议见 docs/modules/bridge.md。所有操作在一个后台线程上按到达顺序执行 */
class KRDatabaseModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        if (method != "query" && method != "batch") return super.call(method, params, callback)
        val a = ModuleSupport.args(params)
        val ctx = appContext.applicationContext
        executor.execute {
            val result = try {
                val db = open(ctx, a.getString("db"))
                if (method == "query") ModuleSupport.ok("rows" to query(db, a.getString("sql"), a.optJSONArray("args"))) else batch(db, a.getJSONArray("statements"))
            } catch (e: Exception) {
                ModuleSupport.fail("sql", e.message ?: e.javaClass.simpleName)
            }
            ModuleSupport.reply(callback, result)
        }
        return null
    }

    private fun batch(db: SQLiteDatabase, statements: JSONArray): JSONObject {
        db.beginTransaction()
        try {
            for (i in 0 until statements.length()) {
                val s = statements.getJSONObject(i)
                db.compileStatement(s.getString("sql")).use { bind(it, s.optJSONArray("args")); it.execute() }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return ModuleSupport.ok()
    }

    /** rawQuery 只能绑定字符串，`WHERE length(x) > ?` 这类没有列类型可参照的比较会出错，所以自己按类型绑定 */
    private fun query(db: SQLiteDatabase, sql: String, args: JSONArray?): JSONArray {
        val rows = JSONArray()
        db.rawQueryWithFactory({ _, driver, table, q -> bind(q, args); SQLiteCursor(driver, table, q) }, sql, null, "").use { c ->
            while (c.moveToNext()) {
                val row = JSONObject()
                for (i in 0 until c.columnCount) {
                    row.put(
                        c.getColumnName(i),
                        when (c.getType(i)) {
                            Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                            Cursor.FIELD_TYPE_FLOAT -> c.getDouble(i)
                            Cursor.FIELD_TYPE_STRING -> c.getString(i)
                            else -> JSONObject.NULL
                        },
                    )
                }
                rows.put(row)
            }
        }
        return rows
    }

    private fun bind(p: SQLiteProgram, args: JSONArray?) {
        for (i in 0 until (args?.length() ?: 0)) {
            when (val v = args!!.get(i)) {
                JSONObject.NULL -> p.bindNull(i + 1)
                is Int -> p.bindLong(i + 1, v.toLong())
                is Long -> p.bindLong(i + 1, v)
                is Number -> p.bindDouble(i + 1, v.toDouble())
                else -> p.bindString(i + 1, v.toString())
            }
        }
    }

    companion object {
        const val MODULE_NAME = "KRDatabaseModule"
        private val executor = Executors.newSingleThreadExecutor()
        private val opened = HashMap<String, SQLiteDatabase>()

        /** 只在 [executor] 线程调用 */
        private fun open(context: Context, name: String): SQLiteDatabase = opened.getOrPut(name) {
            require(name.matches(Regex("[A-Za-z0-9_-]+"))) { "invalid database name" }
            context.openOrCreateDatabase("$name.db", Context.MODE_PRIVATE, null).also { it.enableWriteAheadLogging() }
        }
    }
}
