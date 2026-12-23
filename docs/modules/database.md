# 数据库 `core.db`

## 职责
数据量大、要按条件查询 / 排序 / 分页的内容：聊天记录、行程、消息中心。几十条以内的列表用 [cache](cache.md)。

## 入口
```kotlin
val db = core.database("messages", listOf(
    listOf(sql("CREATE TABLE message(id TEXT PRIMARY KEY, title TEXT NOT NULL, time INTEGER NOT NULL)")),  // 版本 1
    listOf(sql("ALTER TABLE message ADD COLUMN read INTEGER NOT NULL DEFAULT 0")),                         // 版本 2
))
db.execute("INSERT OR REPLACE INTO message(id, title, time) VALUES(?,?,?)", id, title, now)
db.query("SELECT * FROM message ORDER BY time DESC LIMIT ? OFFSET ?", 20, 0) { it["title"].asString() }
```
库对象放在 Repository 里长期持有，不要每次新建。

| 方法 | 说明 |
|---|---|
| `query(sql, args) { row -> }` | 每行是 `JsonObject`，列名为 key |
| `execute(sql, args)` | 一条写操作 |
| `transaction(listOf(sql(...), ...))` | 任何一条失败全部回滚；批量写入一定用它 |

## 规则
- 升级脚本只能往后追加，已发布的不能改；建表与版本号在同一个事务里。
- 参数一律用 `?`，不要拼字符串；类型支持 String / Int / Long / Double / Boolean（存成 0/1）/ null。
- 整数经 JSON 传输，超过 2^53 的（雪花 id）存成 TEXT。
- 按用户隔离的数据把用户 id 放进库名。文件未加密，敏感内容先用 `core.crypto` 加密，密钥放 `core.secure`。

## 原生实现与测试
Android / iOS 用系统自带的 SQLite，鸿蒙用 relationalStore，都在后台线程串行执行。共享层单测用 `FakeSqlEngine`；真实 SQL 行为由 `androidApp` 的 `KRDatabaseModuleTest` 覆盖。
