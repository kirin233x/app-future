# 原生桥接协议 `uikit.bridge`

共享层通过 Kuikly 自定义 Module 调用三端原生能力。本文是**三端实现的唯一协议依据**，改协议时三端 + 本文一起改。

## 通用约定
- 模块名 = Kotlin `moduleName()` = Android `moduleExport` 注册名 = **iOS 类名** = 鸿蒙注册 Map 的 key。
- 参数：JSON 字符串。返回值 / 回调：字符串（JSON 文本或纯值）。
- 调用方式（`BridgeModule`）：

| 方式 | Kotlin | 原生返回 |
|---|---|---|
| 同步 | `callSync(method, json): String` | 方法直接 return 字符串 |
| 异步单次 | `suspend call(method, json): BridgeResult` | 回调一次 `{ok:true, ...}` 或 `{ok:false, code, message}` |
| 异步多次 | `stream(method, json) { event -> 是否终态 }` | 多次回调 `{event:"progress"|"complete"|"error", ...}` |
| 只发不收 | `post(method, json)` | 无回调 |

- 线程：Android 回调统一 post 到主线程；iOS 回调切主线程；鸿蒙 `syncMode()=true` 才能被同步调用，`false` 在 UI 线程执行。

## 注册位置
| 端 | 文件 |
|---|---|
| Kotlin | `uikit/bridge/KuiklyPlatformServices.kt` → `NativeModules.create()`（BasePage 自动注册） |
| Android | `KuiklyRenderActivity.registerExternalModule` |
| iOS | 自动发现（类名 = 模块名，继承 `KRBaseModule`，方法签名 `- (id)method:(NSDictionary *)args`） |
| 鸿蒙 | `kuikly/KuiklyViewDelegate.ets` → `getCustomRenderModuleCreatorRegisterMap` |

## KRKVModule（同步）
| 方法 | 参数 | 返回 |
|---|---|---|
| get | `{id, key, type: string|int|long|bool|double, default}` | 值的字符串（bool 为 "1"/"0"） |
| put | `{id, key, type, value}` | "" |
| contains | `{id, key}` | "1"/"0" |
| remove / clear | `{id, key}` / `{id}` | "" |
| keys | `{id}` | JSON 数组 |

## KRHttpModule
| 方法 | 方式 | 参数 |
|---|---|---|
| request | 异步多次 | `{id, method, url, headers:{}, timeout(秒), bodyBase64?, multipart?:[{name, value} | {name, filePath, fileName, contentType}], downloadTo?, progress:bool}` |
| cancel | 只发不收 | `{id}` |

事件：`{event:"progress", bytes, total}`（total 未知 -1）· `{event:"complete", status, headers:{}, bodyBase64, savedPath?}` · `{event:"error", code: timeout|cancelled|network|io|invalid, message}`。
multipart 非空 = 上传；downloadTo 非空 = 下载（响应体写文件、不回传）。HTTP 4xx/5xx 也是 complete（由共享层判断）。

## KRFileModule（同步）
| 方法 | 参数 | 返回 |
|---|---|---|
| cacheDir / filesDir | — | 绝对路径 |
| exists | `{path}` | "1"/"0" |
| readText | `{path}` | 文本（不存在 ""） |
| writeText | `{path, text, append}` | "1"/"0"，自动建父目录 |
| delete | `{path}` | "1"/"0"，目录递归 |
| size | `{path}` | 字节数，不存在 "-1" |
| list | `{path}` | JSON 数组（文件名，已排序） |
| mkdirs | `{path}` | "1"/"0" |

## KRTrackerModule（只发不收）
| 方法 | 参数 |
|---|---|
| track | `{name, type: custom|click|exposure|page_view|page_leave, params:{}, time}` |
| setUserId | `{userId}`（"" = 登出） |
| setCommonParams | `{params:{}}` |
| flush | `{}` |

原生转给 `TrackerAdapter`（见 [tracker.md](tracker.md)）。

## KRPermissionModule（异步单次）
| 方法 | 参数 | 回调 |
|---|---|---|
| status | `{permission: camera|microphone|location|photos|notifications}` | `{ok:true, status}` |
| request | 同上 | `{ok:true, status}` |
| openSettings | `{}` | 无 |

status：`granted` / `denied` / `permanently_denied` / `not_determined` / `restricted`。

## KRLocationModule（异步单次）
| 方法 | 参数 | 回调 |
|---|---|---|
| current | `{accuracy: high|balanced|low, timeoutMs, maxCacheAgeMs}` | `{ok:true, latitude, longitude, accuracy, altitude, speed, time}`（WGS84）或 `{ok:false, code: timeout|unavailable|disabled|denied, message}` |

## KRCryptoModule（同步，返回 JSON 字符串）
| 方法 | 参数 | 返回 |
|---|---|---|
| aesEncrypt / aesDecrypt | `{mode: gcm|cbc, key, iv, data}`（Base64） | `{ok, data}`；GCM 数据 = 密文 ‖ 16 字节 tag |
| rsaEncrypt | `{spki, pkcs1, data}` | `{ok, data}`；iOS 用 pkcs1，其余用 spki |
| randomBytes | `{size}` | `{ok, data}` |

失败：`{ok:false, message}`。

## KRSystemModule（只发不收）
| 方法 | 参数 |
|---|---|
| setStatusBarStyle | `{darkContent: bool}` |
| openAppSettings | `{}` |
| copyToClipboard | `{text}` |

## 宿主 → 共享层：pageData
宿主打开每个 Kuikly 页面时注入：`apiBaseUrl`、`useMockApi`、`debug`、`deviceModel`、`isDarkMode`、`llmBaseUrl`、`llmApiKey`、`llmModel`。
新增全局配置：三端宿主 + `AppPage.appConfigFrom` + `AppConfig` 一起改。

## 新增 Module
见 [../guide/add-native-capability.md](../guide/add-native-capability.md)。
