package com.carai.app.core.db

import com.carai.app.core.json.asString
import com.carai.app.core.log.Logger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject

/** 一条 SQL。[args] 只支持 String / Int / Long / Double / Boolean（存成 0/1）/ null；永远用 `?` 占位，不要拼接字符串 */
data class Sql(val sql: String, val args: List<Any?> = emptyList())

fun sql(sql: String, vararg args: Any?) = Sql(sql, args.toList())

class DatabaseException(message: String) : Exception(message)

/** SPI：原生 KRDatabaseModule（系统自带 SQLite / 鸿蒙 relationalStore），在后台线程串行执行 */
interface SqlEngine {
    suspend fun query(db: String, statement: Sql): List<JsonObject>
    /** 在一个事务里按顺序执行，任何一条失败全部回滚 */
    suspend fun batch(db: String, statements: List<Sql>)
}

/**
 * 本地数据库：数据量大、要按条件查 / 排序 / 分页的内容（聊天记录、行程轨迹、消息中心）。
 * 几十条以内的列表用 `core.cache` 更简单。
 *
 * ```
 * val db = core.database("messages", listOf(
 *     listOf(sql("CREATE TABLE message(id TEXT PRIMARY KEY, title TEXT NOT NULL, time INTEGER NOT NULL)")),   // 版本 1
 *     listOf(sql("ALTER TABLE message ADD COLUMN read INTEGER NOT NULL DEFAULT 0")),                          // 版本 2
 * ))
 * db.execute("INSERT OR REPLACE INTO message(id, title, time) VALUES(?,?,?)", id, title, now)
 * db.query("SELECT * FROM message ORDER BY time DESC LIMIT ? OFFSET ?", 20, 0) { it["title"].asString() }
 * ```
 * [migrations] 只能往后追加，已发布的版本不能修改。按用户隔离的数据把用户 id 放进库名。
 * 整数经 JSON 传输，超过 2^53 的（雪花 id）存成 TEXT。
 */
class Database(private val engine: SqlEngine, val name: String, private val migrations: List<List<Sql>>) {
    private val log = Logger("Database")
    private val mutex = Mutex()
    private var ready = false

    suspend fun <T> query(sql: String, vararg args: Any?, map: (JsonObject) -> T): List<T> {
        migrate()
        return engine.query(name, Sql(sql, args.toList())).map(map)
    }

    suspend fun execute(sql: String, vararg args: Any?) = transaction(listOf(Sql(sql, args.toList())))

    suspend fun transaction(statements: List<Sql>) {
        if (statements.isEmpty()) return
        migrate()
        engine.batch(name, statements)
    }

    private suspend fun migrate() {
        if (ready) return
        mutex.withLock {
            if (ready) return
            engine.batch(name, listOf(sql("CREATE TABLE IF NOT EXISTS $META(id INTEGER PRIMARY KEY, version INTEGER NOT NULL)")))
            val from = engine.query(name, sql("SELECT version FROM $META WHERE id = 1")).firstOrNull()?.get("version").asString()?.toIntOrNull() ?: 0
            // 用旧版本 App 打开新版本的库：表结构只增不减，照常使用
            for (version in from + 1..migrations.size) {
                // 建表与版本号在同一个事务里：中途被杀不会停在半新半旧的状态
                engine.batch(name, migrations[version - 1] + sql("INSERT OR REPLACE INTO $META(id, version) VALUES(1, ?)", version))
                log.i("$name migrated to $version")
            }
            ready = true
        }
    }

    private companion object {
        const val META = "_schema"
    }
}

/** 单测：记录执行过的语句，查询结果由 [onQuery] 提供；版本表已内置。真实 SQL 的行为由宿主侧测试覆盖 */
class FakeSqlEngine(var onQuery: (Sql) -> List<JsonObject> = { emptyList() }) : SqlEngine {
    val executed = mutableListOf<Sql>()
    private val versions = HashMap<String, Int>()

    override suspend fun query(db: String, statement: Sql): List<JsonObject> {
        if ("_schema" in statement.sql) {
            val v = versions[db] ?: return emptyList()
            return listOf(JsonObject(mapOf("version" to kotlinx.serialization.json.JsonPrimitive(v))))
        }
        return onQuery(statement)
    }

    override suspend fun batch(db: String, statements: List<Sql>) {
        statements.forEach { s ->
            if (s.sql.startsWith("INSERT OR REPLACE INTO _schema")) versions[db] = s.args.first() as Int
            else if ("_schema" !in s.sql) executed += s
        }
    }
}
