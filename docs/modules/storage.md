# 存储 `core.storage`

## 职责
- **键值存储**：三端原生 MMKV，按实例（`KvIds`）隔离，同步读写。
- **文件**：应用沙盒内的文本文件读写、目录操作；二进制文件由网络下载 / 上传直接处理。

## 入口
| 能力 | 写法 |
|---|---|
| KV | `graph.core.kv(KvIds.DEFAULT)`（同一 id 全局单例） |
| 文件 | `graph.core.files` |

## 对外接口

### KeyValueStore
| 方法 | 说明 |
|---|---|
| `getString(key): String?` / `putString(key, value)` | |
| `getInt/Long/Boolean/Double(key, default)` / `putXxx(key, value)` | |
| `contains(key)` / `remove(key)` / `keys()` / `clear()` | |
| `getObject<T>(key): T?` / `putObject(key, value)` | `@Serializable` 对象，JSON 存储（`KvExtensions.kt`） |
| `by kv.boolean("key", default)` / `int` / `long` / `string` / `nullableString` | 属性委托 |

### KvIds（实例划分）
| id | 用途 |
|---|---|
| `KvIds.DEFAULT` | 普通数据 |
| `KvIds.SESSION` | 登录态（退出登录整体清空） |
| `KvIds.SETTINGS` | 用户设置、环境选择、主题模式 |

新增实例：在 `KvIds` 加常量即可，原生侧按 id 自动创建 MMKV 实例。

### FileSystem
| 成员 | 说明 |
|---|---|
| `cacheDir` / `filesDir` | 缓存目录（可被系统清理）/ 持久目录 |
| `exists(path)` / `size(path)`（不存在 -1） | |
| `readText(path): String?` | 不存在返回 null |
| `writeText(path, text, append = false): Boolean` | 自动创建父目录 |
| `delete(path)`（目录递归）/ `list(dir)` / `mkdirs(path)` | |

`Paths.join(a, b)` / `Paths.fileName` / `Paths.parent` / `Paths.extension`：路径工具。

## 用法示例
```kotlin
val kv = graph.core.kv()
kv.putInt("counter", kv.getInt("counter") + 1)

class Prefs(kv: KeyValueStore) {
    var pushEnabled by kv.boolean("push_enabled", true)
}

val files = graph.core.files
val path = Paths.join(files.filesDir, "drafts/note.txt")
files.writeText(path, "hello")
val text = files.readText(path)
```

## 原生实现
| | Android | iOS | 鸿蒙 |
|---|---|---|---|
| KV | `KRKVModule.kt`（MMKV） | `KRKVModule.m`（MMKV） | `KRKVModule.ets`（@tencent/mmkv） |
| 文件 | `KRFileModule.kt`（java.io） | `KRFileModule.m`（NSFileManager） | `KRFileModule.ets`（fileIo） |

MMKV 在宿主启动时初始化：`MainApplication` / `AppDelegate` / `EntryAbility`。

## 测试
`InMemoryKeyValueStore` / `InMemoryKeyValueStoreFactory` / `InMemoryFileSystem`，`CoreGraph.forTest()` 默认使用。

## 注意
- `BasePage.willInit` 阶段不能读写（Module 未初始化），放进 `LaunchedEffect`。
- 敏感数据（token）放 `KvIds.SESSION`；需要加密存储时用 `graph.core.crypto` 加密后再存。
