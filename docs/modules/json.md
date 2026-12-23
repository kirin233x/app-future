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

### 容错序列化器（`LenientSerializers.kt`）
后端字段类型不稳定时在模型上使用，坏掉一个字段不会让整个响应解析失败。

| 写法 | 说明 |
|---|---|
| `LenientString / LenientInt / LenientLong / LenientDouble / LenientBoolean` | 字段类型别名：`"3"` ↔ `3`、`1` / `"true"` → true，解析不了用零值 |
| `ServerTime` | `Instant`：秒 / 毫秒时间戳、数字或字符串、`yyyy-MM-dd HH:mm:ss`、ISO 都能读；写出毫秒。认不出时抛异常（时间没有合理的零值） |
| `LenientListSerializer(元素)` | null / 不是数组 → 空列表；坏元素跳过 |
| `SafeEnumSerializer(name, entries, default) { it.code }` | 未知枚举值回落。`AppJson` 只对有默认值的字段回落，列表元素、Map 值要用它 |
| `TypedPolymorphicSerializer(基类, 兜底, "banner" to …)` | 按类型字段区分的列表（首页楼层），老版本遇到新类型落到兜底 |

```kotlin
@Serializable data class Sku(val id: LenientString = "", val stock: LenientInt = 0, val soldAt: ServerTime? = null)
```
类型别名要给默认值，否则缺字段时仍会失败。只在确实不稳定的接口上用：它会掩盖后端的错误。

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
