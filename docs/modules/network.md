# 网络 `core.net`

## 职责
统一的 HTTP 客户端：GET / POST / PUT / DELETE / PATCH / HEAD、multipart 上传、文件下载、进度回调、取消、拦截器链、错误归一化。
真正发请求的是三端原生网络库：**Android OkHttp · iOS Alamofire · 鸿蒙 `@kit.NetworkKit` http**。

## 入口
| 场景 | 写法 |
|---|---|
| 业务接口（推荐） | `graph.apiClient`：baseUrl 跟随环境，自动带公共头 / Token / 日志 / 重试 |
| 第三方接口 | `graph.core.httpClient(HttpConfig(baseUrl = "https://x.com"))` |
| 单测 | `HttpClient(MockHttpEngine().on(...), HttpConfig(...))` |

## 对外接口

### HttpClient
| 方法 | 说明 |
|---|---|
| `suspend inline fun <reified T> get(path, query = {}, headers = {}): AppResult<T>` | GET 并把 JSON 解析成 T |
| `suspend inline fun <reified T> post(path, body: JsonElement?, headers = {}): AppResult<T>` | POST JSON |
| `put / delete` | 同上 |
| `suspend fun <T> request(method, path, deserializer, query, headers, body): AppResult<T>` | 通用请求 |
| `suspend fun requestText(method, path, query, headers, body): AppResult<String>` | 返回原始文本 |
| `suspend fun send(method, path, query, headers, body: ByteArray?, contentType, multipart, downloadTo, timeoutSeconds, onProgress): AppResult<HttpResponse>` | 最底层，不解析 body |
| `suspend fun upload(path, parts: List<MultipartPart>, headers, timeoutSeconds = 120, onProgress): AppResult<HttpResponse>` | multipart/form-data 上传 |
| `suspend inline fun <reified T> uploadFor(path, parts, headers, onProgress): AppResult<T>` | 上传并解析响应 |
| `suspend fun download(url, savePath, headers, timeoutSeconds = 300, onProgress): AppResult<String>` | 下载到文件，返回路径；url 可为完整 URL |
| `fun newClient(config, extraInterceptors)` | 复用引擎派生新客户端 |
| `fun <T> decode(response, deserializer): AppResult<T>` | 手动解析 |

### 配置与数据类型
| 类型 | 说明 |
|---|---|
| `HttpConfig(baseUrl, baseUrlProvider, defaultHeaders, timeoutSeconds)` | `baseUrlProvider` 每次请求求值，用于环境切换 |
| `MultipartPart.field(name, value)` / `MultipartPart.file(name, filePath, fileName, contentType)` | 上传的表单字段 / 文件（原生直接读文件，不经过 Kotlin 内存） |
| `TransferProgress(bytes, total)` / `.fraction` | 进度，total 未知为 -1 |
| `HttpRequest` / `HttpResponse(status, headers, body, savedPath)` | 引擎层请求 / 响应 |
| `ApiEnvelope<T>` + `unwrap()` | 处理 `{code, message, data}` 结构 |

### 拦截器 `Interceptor`
| 内置 | 作用 |
|---|---|
| `HeadersInterceptor { map }` | 动态公共头 |
| `AuthInterceptor(session)`（domain） | 注入 `Authorization`，401 自动登出 |
| `LoggingInterceptor { HttpLogOptions(..) }` | 请求日志，见「请求日志」；`core.httpClient` 已自动加在最里层，不用自己加 |
| `RetryInterceptor(maxRetries = 2, initialDelayMs = 300, retryPost = false)` | 传输异常与 5xx 指数退避 + 随机抖动重试；只重试 GET 和带 `Idempotency-Key`（`IDEMPOTENCY_KEY_HEADER`）的写请求，上传不重试 |
| `DedupeInterceptor()` | 相同的 GET 同时发出时只请求一次；下载、带进度的请求除外 |
| `CrashHttpInterceptor(crash)` | 请求记进崩溃轨迹（只有方法、路径、状态码） |

自定义：`class SignInterceptor : Interceptor { override suspend fun intercept(chain) = chain.proceed(chain.request.newBuilder().header("X-Sign", sign()).build()) }`

### 请求日志
每次发送有唯一的 key，**每一行都带着它**：在 Logcat / Xcode / 调试面板里搜这个 key，就是这个请求从开始到结束的全部内容。
```
--> [k3FaT9x] POST https://api.x.com/v1/login
    [k3FaT9x] query: from=home
    [k3FaT9x] header Authorization: ***
    [k3FaT9x] body: {"phone":"138****5678"}
<-- [k3FaT9x] 200 POST https://api.x.com/v1/login (132ms, 256B)
    [k3FaT9x] header Content-Type: application/json
    [k3FaT9x] body: {"code":0,...}
```
- 标签是 `Http`。重试、换令牌后重发是 `[k3FaT9x#2]`，搜 `k3FaT9x` 能看到所有次。结尾有三种：状态码、`FAILED`、`CANCELLED`。
- 长内容分成多行 `body` / `body+1`…，超过 `maxBodyChars`（8000）截断；图片、音视频、文件只打印大小。
- 所有 `core.httpClient(..)` 创建的客户端都自动打日志；大模型客户端不打内容（对话里可能有个人信息）。
- 开关：调试面板「网络日志」（`graph.httpLog`）：请求头、内容、是否脱敏，重启后保持。**正式包固定只打印请求行和结果行，必须脱敏。**
- 脱敏规则见 [mask.md](mask.md)。关闭脱敏只影响本机控制台。

### 错误
所有方法不抛业务异常，返回 `AppResult`。失败时 `AppError`：`Network`（断网 / 超时）、`Http(status, body)`、`Business(code, msg)`、`Unauthorized`、`Parse`。UI 展示用 `error.userMessage`。

## 用法示例
```kotlin
// GET + 解析
@Serializable data class Vehicle(val vin: String, val name: String)
graph.apiClient.get<List<Vehicle>>("/vehicles").onSuccess { list = it }.onFailure { overlay.toast(it.userMessage) }

// POST JSON
graph.apiClient.post<Order>("/orders", jsonBody(CreateOrder(sku = "A1")))

// 上传（带进度）
graph.apiClient.uploadFor<UploadResult>(
    "/files", listOf(MultipartPart.field("type", "avatar"), MultipartPart.file("file", localPath, contentType = "image/jpeg")),
) { p -> progress = p.fraction }

// 下载
val path = Paths.join(graph.core.files.cacheDir, "manual.pdf")
graph.core.httpClient(HttpConfig()).download("https://cdn.x.com/manual.pdf", path) { p -> progress = p.fraction }

// 取消：直接取消协程（页面销毁时 rememberSafeScope 自动取消），原生请求随之取消
val job = scope.launch { client.download(...) }; job.cancel()
```

## 原生实现
| 端 | 文件 | 说明 |
|---|---|---|
| Android | `androidApp/.../module/KRHttpModule.kt` | OkHttp 全局 `client`（连接池 / 证书 / 代理在这里配） |
| iOS | `iosApp/iosApp/Modules/KRHttpModule.m` + `Swift/KRAlamofireClient.swift` | Alamofire `Session` |
| 鸿蒙 | `ohosApp/.../modules/KRHttpModule.ets` | `http.createHttp()`；上传 `multiFormDataList`，下载 `requestInStream` 流式写文件。PATCH 以 POST + `X-HTTP-Method-Override` 发送 |

协议详见 [bridge.md](bridge.md#krhttpmodule)。

## 测试
`MockHttpEngine().on(HttpMethod.GET, "/path") { MockHttpEngine.json(200, "...") }`，会模拟进度回调与下载结果。路径带参数用模板 `route(HttpMethod.GET, "/posts/{id}") { req -> … }`，`req.path("id")` / `query()` / `header()` / `bodyText` 取值。参考 `CapabilityTest.httpBaseUrlFollowsEnvironmentAndUploadDownload`。

## 令牌刷新
`AuthInterceptor` 在令牌快过期时先换新再发请求，收到 401 时换新后重试一次；多个请求同时遇到过期只换一次。换不到（`refreshToken` 失效）才登出，网络失败不登出。接口 `POST /auth/refresh {refreshToken}` → `{token, refreshToken, expiresIn, refreshExpiresIn}`（秒）；登录接口返回同样的字段。

## 离线
网络状态、缓存策略、离线写队列见 [cache.md](cache.md)。公共头自动带 `Accept-Language`（[i18n.md](i18n.md)）。

## 注意
- 只能在 Kuikly 线程调用（Compose 协程默认就是）。
- 大文件用 `upload` / `download`，不要把文件读进内存再 POST。
- 后端未就绪：`AppConfig.useMockApi = true` 时业务请求走 `domain/api/MockApi.kt`（按业务拆在 `domain/api/mock/`）。
