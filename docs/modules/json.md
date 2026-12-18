# JSON `core.json`

## 职责
全局统一的 kotlinx.serialization 配置 + 动态 JSON 工具（不定义 Model 也能取值）。

## 对外接口
| API | 说明 |
|---|---|
| `AppJson` | 全局 `Json`：忽略未知字段、宽松解析、null / 非法枚举回落默认值、编码默认值、null 字段不输出 |
| `PrettyJson` | 带缩进（调试展示） |
| `jsonBody(obj)` | `@Serializable` 对象 → `JsonElement`（HttpClient 的 body） |
| `parseJsonOrNull(text): JsonElement?` | 解析失败返回 null |
| `JsonElement.path("a.b[0].c"): JsonElement?` | 路径取值 |
| `asString() / asInt() / asLong() / asDouble() / asBoolean()` | 安全取基础值（类型不符返回 null） |
| `Any?.toJsonElement()` | Map / List / 基础类型 → JsonElement |
| `JsonElement.toKotlin(): Any?` | JsonElement → Map / List / 基础类型（整数为 Long） |

## 用法示例
```kotlin
@Serializable data class User(val id: String, val name: String)
val user = AppJson.decodeFromString<User>(text)
val text = AppJson.encodeToString(user)

val e = parseJsonOrNull(resp) ?: return
val city = e.path("data.address.city").asString()
val firstTag = e.path("data.tags[0]").asString()

graph.apiClient.post<Unit>("/track", mapOf("k" to 1, "list" to listOf("a")).toJsonElement())
```

## 注意
- 字段默认值与 `@SerialName` 按 kotlinx.serialization 规则；鸿蒙版本是 1.7.1-KBA，API 与官方一致。
- Kuikly 自带的 `JSONObject` 只在 uikit 桥接层使用，业务代码一律用 kotlinx。
