# 安全存储 `core.secure`

## 职责
用系统密钥保护的少量敏感数据：登录令牌、数据库密钥、数字钥匙凭证。普通数据仍用 [storage](storage.md)。

## 入口
`core.secure: SecureStore`（原生 `KRSecureModule`，同步）

## 对外接口
| 方法 | 说明 |
|---|---|
| `get(key): String?` | 不存在，或系统密钥失效解不开时返回 null |
| `put(key, value): Boolean` | 是否真正写入；个别机型的密钥库会失败，必须处理 |
| `remove(key)` / `clear()` | |

登录态只放在这里（`SessionStore`），令牌从不以明文落盘：
- 写不进去：登录只在本次运行有效，`sessionManager.savedOnDevice` 变成 false，「我的」页提示下次要重新登录。
- 旧版本存在 KV 里的明文登录态：首次启动搬进来并删除；搬不进去也删除。
- 退出登录时连删除都失败：`KvIds.SESSION` 里记着「已作废」，重启不会恢复。
- 内容损坏：按未登录处理，日志里不带原文。读不出来和没有存过，`get` 都返回 null，处理也一样。

## 原生实现
| 端 | 实现 |
|---|---|
| Android | Keystore 里的 AES-GCM 密钥加密，密文落盘 |
| iOS | Keychain（仅本机、首次解锁后可读）。Keychain 不随卸载清除，`InstallAwareSecureStore` 在重装后首次读写时清空 |
| 鸿蒙 | 关键资产存储（Asset Store）保存 AES 密钥，密文在 MMKV（单条资产上限 1024 字节） |

## 测试
`InMemorySecureStore(broken = true)` 模拟密钥库不可用；`SessionSecurityTest` 覆盖写入、迁移、删除失败和重启恢复。

## 注意
单次几毫秒到几十毫秒：启动时读一次放内存，不要在列表、动画里反复读。
