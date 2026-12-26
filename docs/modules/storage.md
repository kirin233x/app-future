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
| `KvIds.SESSION` | 安全存储不可用时登录态的退路（退出登录整体清空） |
| `KvIds.SETTINGS` | 用户设置、环境选择、主题模式 |

新增实例：在 `KvIds` 加常量即可，原生侧按 id 自动创建 MMKV 实例。

### FileSystem
| 成员 | 说明 |
|---|---|
| `cacheDir` / `filesDir` | 缓存目录（可被系统清理）/ 持久目录 |
| `exists(path)` / `size(path)`（不存在 -1） | |
| `readText(path): String?` | 不存在返回 null |
| `writeText(path, text, append = false): Boolean` | 自动创建父目录 |
| `move(from, to): Boolean` | 移动或改名，覆盖已有文件 |
| `delete(path)`（目录递归）/ `list(dir)` / `mkdirs(path)` | |

`Paths.join(a, b)` / `Paths.fileName` / `Paths.parent` / `Paths.extension`：路径工具。

### 草稿与最近使用 `core.recent`
| 入口 | 说明 |
|---|---|
| `core.drafts.save / load / remove(key, .., serializer)` | 草稿箱：按登录用户隔离，30 天作废；输入时配合防抖保存，提交成功后删除 |
| `graph.searchHistory(scene)`（`RecentList`） | 搜索历史：新的在前、去重、最多 10 条；`items` 是 StateFlow |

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
- 敏感数据（令牌、密钥）放 [`core.secure`](secure.md)，不要放 KV。
