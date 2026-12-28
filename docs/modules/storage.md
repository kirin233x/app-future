# 存储 `core.storage`

## 职责
- **键值存储**：三端原生 MMKV，按实例（`KvIds`）隔离，同步读写。
- **文件**：应用沙盒内的文本文件读写、目录操作；二进制文件由网络下载 / 上传直接处理。

## 入口
| 能力 | 写法 |
|---|---|
| 属于账号的数据 | `graph.core.accounts.current` |
| 属于手机的数据 | `graph.core.kv(KvIds.DEFAULT)`（同一 id 全局单例） |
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

### 属于账号还是属于手机
存之前先问一句：**换一个账号登录，这条数据还应该在吗？**

| | 不应该在：属于账号 | 应该在：属于手机 |
|---|---|---|
| 存在哪里 | `core.accounts.current`，每个账号一个单独的 KV 实例，没登录时是访客的 | `core.kv(KvIds.X)` |
| 键怎么写 | 直接写 `"browsing"`，**不带用户 id** | 同左 |
| 现有的 | 草稿、浏览记录、通知偏好、助手常用功能、看过的引导和红点、位置恢复、按账号记录的协议、选中的车 | 主题、语言、环境、远程配置、隐私协议、搜索历史、上次登录的手机号 |
| 退出登录 | 留着，再登录还在 | 不变 |
| 注销账号 | **整个实例清空，不用另外登记** | 搜索历史和手机号：没有别的账号在用这台手机才清；其余不变 |

- 账号随时会换：每次读写时取 `core.accounts.current`，不要存成变量。内存里还有一份状态的，状态和它的存储要一起换，参考 `BrowsingHistory`。
- 下面几样不在 `core.accounts` 里，各自认得自己是谁的，注销时单独清（`DeleteAccountUseCase`）：离线队列和图片上传（每条带 `userId`）、指纹验证的密钥（`core.secure`）、`core.cache` 的 `perUser` 数据（换账号就清）、没有结果的控车记录（退出就清）。**新功能不要再加这种例外。**

### KvIds（按设备存的实例）
| id | 用途 |
|---|---|
| `KvIds.DEFAULT` | 普通数据 |
| `KvIds.SESSION` | 登录态是否作废的标记，不含令牌（令牌只在 [`core.secure`](secure.md)） |
| `KvIds.SETTINGS` | 用户设置、环境选择、主题模式 |
| `KvIds.RECENT` | 搜索历史 |

新增实例：在 `KvIds` 加常量即可，原生侧按 id 自动创建 MMKV 实例。

### FileSystem
| 成员 | 说明 |
|---|---|
| `cacheDir` / `filesDir` | 缓存目录（可被系统清理）/ 持久目录 |
| `exists(path)` / `size(path)`（文件字节数，不存在 -1；目录的大小用下面的 `core.storage`） | |
| `readText(path): String?` | 不存在返回 null |
| `writeText(path, text, append = false): Boolean` | 自动创建父目录 |
| `move(from, to): Boolean` | 移动或改名，覆盖已有文件 |
| `delete(path)`（目录递归）/ `list(dir)` / `mkdirs(path)` | |

`Paths.join(a, b)` / `Paths.fileName` / `Paths.parent` / `Paths.extension`：路径工具。

### 占用统计与清理 `graph.core.storage`
| 方法 | 说明 |
|---|---|
| `usage(): AppResult<StorageUsage>` | 按 `StorageKind` 分类的字节数、手机剩余和总空间；目录在后台线程遍历 |
| `clear(kinds)` | 清理选中的分类 |
| `cleanOldTempFiles()` | 删 3 天前的临时文件，启动后空闲时自动执行 |
| `explain(error): AppError` | 选图、下载失败时调用：手机剩余不到 50 MB 时换成「存储空间不足」，否则原样返回 |

| 分类 | 内容 |
|---|---|
| `IMAGE` | 图片库的磁盘缓存：Android Glide、iOS SDWebImage、鸿蒙系统图片组件 |
| `WEB` | 网页缓存；不清 Cookie 和网页本地存储，网页登录不会退出 |
| `DATA` | `core.cache`，按字符数估算 |
| `TEMP` | `CacheDirs` 里的目录：选图、拍照、下载 |
| `LOG` | `core.fileLog` |
| `OTHER` | 其余全部，不能清理 |

新功能要写临时文件时，在 `CacheDirs` 加一个目录名并写到 `Paths.join(files.cacheDir, CacheDirs.XXX)`，统计和自动清理就都有了。

### 还要用的文件 `core.keptFiles`
`CacheDirs` 里的文件 3 天后自动删除，系统缺空间时也会删。没传完的照片这类还要用的，移到 `KeptFiles`：
| 方法 | 说明 |
|---|---|
| `keep(owner, path): String?` | 移到 `filesDir/kept/归属/`，返回新文件名；失败返回 null |
| `path(owner, name)` | 当前的绝对路径。本地只存归属和文件名：iOS 更新 App 后绝对路径会变 |
| `release(owner)` / `release(owner, name)` | 用完必须删除，不会自动过期 |
| `sweep(alive)` | 删掉没人认领的，启动时由使用方调用 |

清理缓存、自动清理都不会碰这里。

### 下载到本地再用的资源
先下到临时名字，检查大小，再 `move` 到正式名字，坏文件不会顶掉能用的。大文件用 `download(resume = true)`，已包含这几步；开屏图见 [promotion](promotion.md)。

用户入口：设置 → 存储空间（`StoragePage`）。大小显示用 `Formats.fileSize(bytes)`。

### 草稿与最近使用 `core.recent`
| 入口 | 说明 |
|---|---|
| `core.drafts.save / load / remove(key, .., serializer)` | 草稿箱：按登录用户隔离，30 天作废；输入时配合防抖保存，提交成功后删除。位置恢复见下文 |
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
| 文件 | `KRFilesModule.kt`（java.io） | `KRFilesModule.m`（NSFileManager） | `KRFilesModule.ets`（fileIo） |
| 占用统计 | `KRStorageModule.kt` | `KRStorageModule.m` | `KRStorageModule.ets` |

鸿蒙的图片组件没有提供缓存大小和清理的接口，按缓存目录里的文件统计，**规则没有在真机上核对过**。

MMKV 在宿主启动时初始化：`MainApplication` / `AppDelegate` / `EntryAbility`。

## 测试
`InMemoryKeyValueStore` / `InMemoryKeyValueStoreFactory` / `InMemoryFileSystem`，`CoreGraph.forTest()` 默认使用。

## 位置恢复 `core.restore`
App 在后台被系统回收后，30 分钟内再打开，回到原来的 Tab、频道、分类和列表位置。

| 要恢复什么 | 写法 |
|---|---|
| 一个选择（筛选、频道） | `var category by rememberRestored("mall.category")`；取出来的值可能已经下架，用之前检查 |
| 分页列表的位置 | `PagingList` / `PagingStaggeredGrid` 传 `restoreKey`（同时传 `key`） |
| 底部 Tab | 主页已接好 |

- 记的是**哪一项**加滑出去的像素，不是第几项：前面插了新内容不会错位；那一项被删掉时，按原来的顺序找最近的一项。不在第一页时接着加载，最多 5 页，找不到就停在最上面。这期间用户自己滑了就不再动。
- **页面开着的时候换排版**（社区推荐流单列换双列）：两种列表用同一个 `Paginator`、同一个 `restoreKey`，就会接着看同一条，记在 `Paginator.anchor`，不经过存盘。滑到一半换也按当时看到的算；同一条在两种排版里高度不同，按比例换算。折叠屏展开、改列数时列表组件没有换，位置由它自己保持。
- 切到后台时才存盘，读一次就作废；换账号、超过 30 分钟都不恢复。所以恢复出来的页面就算崩溃，下次也不会再进去。
- 只放「在看哪里」。表单用 `core.drafts`；令牌、待确认的操作（控车、支付、提交）不能放，也不会恢复确认框。
- 三端差异：Android 系统会重建整个页面栈，需要登录的页面如果登录已失效就回到主页；iOS、鸿蒙只恢复主页，不恢复打开过的二级页面。
- 有恢复目标时不展示开屏图。

测试：`PageRestoreTest`（找位置、跨页、刷新、用户滑动）、`FeedPositionTest`（真实社区页换排版）、`PagePreviewTest.comesBackToTheSamePost`。

## 注意
- `BasePage.willInit` 阶段不能读写（Module 未初始化），放进 `LaunchedEffect`。
- 敏感数据（令牌、密钥）放 [`core.secure`](secure.md)，不要放 KV。
