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
| `get<T>(path, query, headers)` / `post<T>(path, body, query, headers)` / `put<T>` / `delete<T>` | 解析成对象 |
| `request(method, path, deserializer, query, headers, body): AppResult<T>` | 解析成对象（手动给 serializer） |
| `requestJson(method, path, ..): AppResult<JsonElement>` | JSON 树，结构不固定时用：`json.path("a.b[0]").asString()` |
| `requestText(method, path, ..): AppResult<String>` | 文本，不解析 |
| `requestRaw(method, path, ..): AppResult<HttpResponse>` | 原始响应：`status`、`headers`、`body`（字节） |
| `cached<T>(path, query): Cached<T>?` / `removeCached(path)` | 读 / 删接口缓存，见「接口缓存」 |
| `suspend fun send(method, path, query, headers, body: ByteArray?, contentType, multipart, downloadTo, timeoutSeconds, onProgress): AppResult<HttpResponse>` | 最底层，不解析 body |
| `suspend fun upload(path, parts: List<MultipartPart>, headers, timeoutSeconds = 120, onProgress): AppResult<HttpResponse>` | multipart/form-data 上传 |
| `suspend inline fun <reified T> uploadFor(path, parts, headers, onProgress): AppResult<T>` | 上传并解析响应 |
| `suspend fun download(url, savePath, headers, timeoutSeconds = 300, resume = false, onProgress): AppResult<String>` | 下载到文件，返回路径；url 可为完整 URL；`resume = true` 断点续传 |
| `suspend fun sse(method, path, query, headers, body, timeoutSeconds = 300) { SseEvent -> }: AppResult<Unit>` | 流式响应，每来一条回调一次 |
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
| `AuthInterceptor(..)`（domain） | 注入 `Authorization`，401 统一换令牌后重发，见「令牌刷新」；只发给业务域名 |
| `HttpCacheInterceptor(store, varyBy)` | 接口缓存；放在最前面 |
| `HostRulesInterceptor`（自动） | 按域名加请求头、证书，见「按域名配置」 |
| `LoggingInterceptor { HttpLogOptions(..) }` | 请求日志，见「请求日志」；`core.httpClient` 已自动加在最里层，不用自己加 |
| `ServerTimeInterceptor(serverClock, clock, accepts)` | 校准服务器时间，见「服务器时间」 |
| `RetryInterceptor(maxRetries = 2, initialDelayMs = 300, retryPost = false)` | 传输异常与 5xx 指数退避 + 随机抖动重试；只重试 GET 和带 `Idempotency-Key`（`IDEMPOTENCY_KEY_HEADER`）的写请求，上传不重试 |
| `DedupeInterceptor()` | 相同的 GET 同时发出时只请求一次；下载、带进度的请求除外。写操作结束后发出的 GET 不和之前的合并；数据是别处改的（推送、车端执行完指令）时请求带 `headers = DedupeInterceptor.FRESH` |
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
- 开关：调试面板「网络」（`graph.httpDebug`）：请求头、内容、是否脱敏，重启后保持。**正式包固定只打印请求行和结果行，必须脱敏。**
- 脱敏规则见 [mask.md](mask.md)。关闭脱敏只影响本机控制台。

### 接口缓存
**请求永远走网络，缓存只在你主动读的时候给。** 要存哪个接口，就在请求时带上缓存请求头；不带就不存。
```kotlin
// 1. 请求并存下来（等于加请求头 X-Cache-Store: true）
graph.apiClient.get<ApiEnvelope<Home>>("/home", headers = HttpCache.STORE).unwrap().onSuccess { home = it }

// 2. 主动读上次存的：同步、不发请求，没存过返回 null
val saved = graph.apiClient.cached<ApiEnvelope<Home>>("/home")   // saved?.value?.data、saved?.savedAtMillis
```
页面先显示上次的内容、再刷新：
```kotlin
var home by remember { mutableStateOf(graph.apiClient.cached<ApiEnvelope<Home>>("/home")?.value?.data) }
LaunchedEffect(Unit) { repo.home().onSuccess { home = it }.onFailure { overlay.showError(it) } }
```
- 读的时候路径和参数要和请求时一样。是否太旧由页面按 `savedAtMillis` 决定。
- 按 URL、参数、登录用户、语言分开存；登出、切换环境时清空；总量有上限，超出淘汰最久没用的。提交修改后用 `removeCached("/orders")` 删掉这个路径开头的缓存。
- 带了请求头也不会存：非 2xx、业务码不为 0、响应头 `Cache-Control: no-store`、图片等非文本、超过 500KB。原来的缓存保留。
- 只支持 GET。`X-Cache-Store` 只在 App 内部用，不会发给服务端。
- **MMKV 是明文**：带令牌、证件号的接口不要存。
- 要存加工过的数据、多个接口合并的结果，或要自动的过期 / 断网兜底策略，用 [`core.cache`](cache.md)。底层是同一份存储。

### 按域名配置：AK / 签名、自签名证书
都登记在 `domain/env/ApiHosts.kt` 的 `rules`，对所有客户端生效，**业务代码不用管**：
```kotlin
HostRule(listOf("api.x.com", "*.y.com"), headers = { req -> mapOf("X-Channel" to "app") })       // 专属请求头
HostRule(listOf("inner.x.com"), tls = TlsTrust(certificates = listOf(INNER_CA_PEM)))              // 自签名证书 / 内部 CA
HostRule(listOf("pay.x.com"), tls = TlsTrust(pins = listOf("sha256/在用的…", "sha256/备用的…")))   // 公钥固定
```
| 规则 | 说明 |
|---|---|
| 域名 | `api.x.com` 只匹配自己；`*.x.com` 匹配所有子域名，不含 `x.com` |
| 请求头 | 每次发送前计算，重试会重新签名；调用方自己写了同名请求头时以调用方为准；默认只给 https 加（`allowHttp = true` 放开） |
| AK / SK | 已接好：填 `app.apiAccessKey` / `app.apiSecretKey`（iOS、鸿蒙同名键去掉 `app.`）就会给业务域名签名。**SK 只参与计算、不发送**；签名格式在 `AkSkSigner`，按服务端约定修改 |
| 自签名证书 | PEM 文本写进代码即可（证书是公开的；**私钥不能放**，会直接报错）。只是额外信任这张证书，域名、有效期照常检查，所以证书的 SAN 里要有这个域名或 IP |
| 公钥固定 | 至少写两个，否则服务器换密钥后旧版 App 全部断网。要固定**服务器自己的证书**（鸿蒙只比对它，Android / iOS 也接受 CA） |

算公钥：
```bash
openssl s_client -connect pay.x.com:443 -servername pay.x.com </dev/null | openssl x509 -pubkey -noout | openssl pkey -pubin -outform der | openssl dgst -sha256 -binary | base64
```
**跳过证书校验**（联调用）：
- 全部域名：调试面板「网络 → 跳过证书校验」，重启后保持，用完关掉。
- 单个域名：`HostRule(listOf("dev.x.com"), tls = TlsTrust.SKIP)`。
- **只在调试包生效，正式包按系统默认校验**：跳过之后，同一个 Wi-Fi 里的人就能看到并修改全部内容，包括登录令牌。安卓正式包里不含这段代码，应用市场扫描不会报「信任所有证书」。正式环境的自签名接口请登记证书。
- 跳过时日志里每个请求都有一行警告。

证书不通过时返回 `AppError.Network("证书校验失败…")`，不会重试。

限制：
- **打进 App 的 SK 能被反编译拿到**，只能拦住随手调接口的人；真正的权限要靠登录令牌。权限大的密钥（云服务主账号等）放服务端。
- 服务端重定向到别的域名时，系统网络库会把自定义请求头一起带过去；需要签名的接口不要跨域名重定向。
- 证书配置只对 HTTP 请求生效，网页（WebView）、图片加载、WebSocket 仍用系统校验。

### 断点续传
```kotlin
client.download(url, path, resume = true) { p -> progress = p.fraction }
```
- 断网、超时会自动接着下，连续 3 次没有进展才返回失败；取消协程就是暂停，下次用同样的参数调用从断开处继续，杀进程后也可以。
- 下载中写在 `path.part`，完成后才改名成 `path`，不会留下半个文件；放弃下载时自己删掉 `path.part` 和 `path.part.meta`。
- 服务端要支持 `Range`，并返回 `ETag` 或 `Last-Modified`；不支持时从头下。文件在服务端变了也会从头下。
- 只在 App 运行时下载，不是系统的后台下载。安装包这类文件，下完自己校验 SHA-256。

### 流式响应（SSE）
```kotlin
graph.apiClient.sse(HttpMethod.POST, "/chat", body = jsonBody(req)) { e -> text += e.data }
```
- 挂起到服务端结束；取消协程就断开。中途断开返回失败，已经回调的内容不撤回，也不自动重试。
- `timeoutSeconds` 是整个连接的上限，不是两条之间的间隔。要一直连着收消息用[长连接](socket.md)。
- 大模型对话用 `LlmClient.chat(messages, tools) { 目前的全部文字 -> }`，助手已经这样显示。

### 压缩
普通请求默认带 `Accept-Encoding: gzip`，三端自动解压，拿到的就是原文。下载默认 `identity`：压缩后没有总长度，进度条没法显示；文件本来也压不动。需要时在 `headers` 里自己写。

### 错误
所有方法不抛业务异常，返回 `AppResult`。失败时 `AppError`：`Network`（断网 / 超时）、`Http(status, body)`、`Business(code, msg)`、`Unauthorized`、`Parse`。UI 展示用 `error.userMessage`。

### 熔断 `core.breakers`
一项能力连续不可用时先停一会儿，期间直接返回失败，让界面马上用备用内容，不让用户每次都等到超时。只给**有备用方案**的能力用：
```kotlin
class RemoteMallRepository(.., private val homeBreaker: CircuitBreaker)   // 组装：core.breakers["mall_home"]
homeBreaker.run { http.get<ApiEnvelope<MallHome>>("/mall/home").unwrap() }
```
| 状态 | 表现 |
|---|---|
| 正常 | 照常请求。连续 `failures`（默认 3）次不可用后停用，中间成功一次就重新数 |
| 停用 | 不发请求，返回 `error.isCircuitOpen`。界面换备用内容或隐藏，不要显示「点击重试」 |
| 试探 | 停用 `coolDownMs`（默认 30 秒）后，放**一个**请求去试：成功就恢复，失败停用时间翻倍，最多 10 分钟 |

- 默认只有传输失败、解析失败、5xx、429 算不可用；业务码失败、401、404 说明服务是通的，不算。不同的能力可以传自己的 `BreakerPolicy`。手机断网时的失败也不算。
- **不会重试任何请求**。控车、下单、支付这类写操作不要接熔断：失败了要让用户看到结果，由用户决定要不要再来一次。
- 状态在进程内，重启清零。停用和恢复都记日志、上报 `circuit`（名称、原因、停用多久），调试面板 → 熔断可以查看。

| 已接入 | 停用时 |
|---|---|
| `assistant_cloud` 助手云端 | 直接用本地识别的结果反问。云端 15 秒没有任何回应也按失败算。远程开关 `assistant_cloud_enabled` |
| `mall_home` 精选顶部 | 隐藏运营图、公告和分类，商品列表照常。远程开关 `mall_promos_enabled` 只关运营图和公告 |

## 用法示例
```kotlin
// GET + 解析
@Serializable data class Vehicle(val vin: String, val name: String)
graph.apiClient.get<List<Vehicle>>("/vehicles").onSuccess { list = it }.onFailure { overlay.showError(it) }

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
| Android | `androidApp/.../module/KRHttpModule.kt` | OkHttp 全局 `client`（连接池 / 代理在这里配）；证书在 `HttpTls.kt` |
| iOS | `iosApp/iosApp/Modules/KRHttpModule.m` + `Swift/KRAlamofireClient.swift` | Alamofire `Session`；证书在 `Swift/KRServerTrust.swift` |
| 鸿蒙 | `ohosApp/.../modules/KRHttpModule.ets` | `http.createHttp()`；上传 `multiFormDataList`，下载 `requestInStream` 流式写文件。证书写到沙盒 `files/certs/` 后传 `caPath`。PATCH 以 POST + `X-HTTP-Method-Override` 发送 |

协议详见 [bridge.md](bridge.md#krhttpmodule)。

## 测试
`MockHttpEngine().on(HttpMethod.GET, "/path") { MockHttpEngine.json(200, "...") }`，会模拟进度回调与下载结果。路径带参数用模板 `route(HttpMethod.GET, "/posts/{id}") { req -> … }`，`req.path("id")` / `query()` / `header()` / `bodyText` 取值。参考 `CapabilityTest.httpBaseUrlFollowsEnvironmentAndUploadDownload`。

## 令牌刷新（401）
`AuthInterceptor` 在令牌快过期时先换新再发请求，收到 401 时换新后重试一次；多个请求同时遇到过期**只换一次**：先到的去换，其余等结果；换完之后才收到旧令牌 401 的请求，直接用新令牌重发，不会再换。发起换令牌的页面关闭了也会换完。令牌只发给当前环境的业务域名，下载 CDN 文件、请求第三方地址不会带上。换不到（`refreshToken` 失效）才登出，网络失败不登出。**请求只用发起时那次登录的令牌**：期间退出或重新登录过（同一个账号也算），旧请求按 401 返回，不会用新令牌重发，也不会让新登录退出。接口 `POST /auth/refresh {refreshToken}` → `{token, refreshToken, expiresIn, refreshExpiresIn}`（秒）；登录接口返回同样的字段。

## 服务器时间
业务接口每次返回都用响应头 `Date` 校准 `core.serverClock`（`ServerTimeInterceptor`），AK / SK 签名的时间戳取自它。手机时间不准导致 401 / 403 时，校准后重新签名、自动再发一次；仍被拒绝才走换令牌。CDN 缓存的响应（`Age` 大于 0）和其他域名不参与校准。

## 旧响应晚到
同一份数据的几个请求可能乱序返回。会写进全局状态的数据放在 `OrderedState` 里（`VehicleManager`、`MessageCenter`、`NotificationSettings` 已接），「能不能写」和「写进去」是一次原子操作，Kuikly 页面和原生页面在两条线程上同时用也不会乱：
```kotlin
private val data = OrderedState(State(session.loginId))
val status = data.view { it.status }                          // 给页面看的 StateFlow

val ticket = data.start()                                     // 发请求之前
repo.status(vin).onSuccess { s -> data.commit(vin, ticket) { now -> if (now.login == loginId) now.copy(status = s) else null } }
data.edit(GARAGE) { it.copy(vehicles = it.vehicles + new) }    // 本地改了数据：之前发出的请求随即作废
data.settled({ it.status }) { cache.put(..) }                  // 写成功以后再写存储、角标，最后留下的一定是最新的
```
不要写成「先判断，再赋值」两步：判断完可能被另一条线程插进来，旧数据照样盖掉新的。`change` 里只算新值，不写存储、不发请求。只比较请求的先后，不比较手机时间；接口以后带了可靠的版本号，改成比较版本号。
`rememberResource`、`Paginator` 自己会取消或丢弃旧结果，不需要它。

## 操作途中换了账号
令牌保证的是「一个请求」只用一次登录。请求成功后还要**通知别处、接着发下一个请求、断网时排队**的，整件事放进 `session.sameLogin`（业务模块里是 `ctx.session`）：
```kotlin
session.sameLogin { repo.cancel(order.id) }.onSuccess { events.post(OrderChanged(it)) }
```
期间退出、换账号、重新登录（同一个账号也算）都返回 `AppError.Unauthorized`：还没发的不再发，已经返回的结果作废，后面的 `onSuccess` 不会执行。一串操作由用户一次点击引起、分几次提交的（购物车连点加号），开头取一次 `loginId`，每次都传同一个 `sameLogin(loginId) { … }`，参考 `CartViewModel.setCount`。
只读的请求不用包：`rememberResource`、`Paginator` 随页面取消，写进全局状态的按上一节核对 `loginId`。

## 离线
网络状态、缓存策略、离线写队列见 [cache.md](cache.md)。公共头自动带 `Accept-Language`（[i18n.md](i18n.md)）。

## 注意
- 只能在 Kuikly 线程调用（Compose 协程默认就是）。
- 大文件用 `upload` / `download`，不要把文件读进内存再 POST。
- 后端未就绪：`AppConfig.useMockApi = true` 时业务请求走 `domain/api/MockApi.kt`（按业务拆在 `domain/api/mock/`），可以一个业务一个业务地换成真接口，见下。

## 按业务切换真接口和 Mock
实现在 `domain/api/ApiSources.kt`。业务名就是 `MockApi.install` 里每个 `group` 的名字，每一行后面有说明。

| `useMockApi` | `realApis` | 结果 |
|---|---|---|
| `false` | 不起作用 | 全部真接口。**正式包必须这样** |
| `true` | 空 | 全部 Mock（默认） |
| `true` | `auth,service` | 登录、服务走真接口，其余 Mock |

两种改法：
- **配置文件**：Android `app.realApis`，iOS、鸿蒙 `realApis`，逗号分隔，要重新编译。名字写错会打错误日志，调试面板里也会显示。
- **调试面板 → 接口来源**：一个业务一个开关，杀掉 App 再打开生效，不用重新编译。之后配置文件改了，以配置文件为准。

要知道的：
- **先换 `auth`**。登录还是 Mock 时，真接口收不到令牌（假令牌不会发出去），要登录的接口返回 403，日志标签 `ApiSources` 会写明原因。
- **按路径认业务**：把 Repository 的路径改成真的，要同时改 Mock 里的路径。没登记的路径不会发给真服务器，返回 404 并打日志。
- 换了来源，下次启动会清掉接口缓存、排队的操作和上传；登录的来源变了会退出登录。
- **有关联的业务一起换**，否则编号对不上：`mall`、`cart`、`order` 是一组；`vehicle` 换成真的以后，`trip`、`scene` 等还是 Mock 时查不到真车的数据。
- 页面里按来源显示提示用 `graph.usesMock("vehicle")`。
