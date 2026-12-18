# 缓存 `core.cache`

## 职责
接口数据的本地缓存（首页楼层、车辆状态、配置），实现「先展示缓存，再刷新网络」。存在独立的 KV 实例 `KvIds.CACHE`（`app_cache`），清缓存不影响登录态和设置。

## 入口
`core.cache: CacheStore`

## 对外接口
| 方法 | 说明 |
|---|---|
| `put(key, value, serializer)` | 写入，带写入时间 |
| `getEntry(key, serializer): Cached<T>?` | 读（不管是否过期）；`Cached(value, fromCache, savedAtMillis)` |
| `get(key, serializer, maxAgeMs): T?` | 读未过期的值 |
| `isExpired(entry, maxAgeMs)` | |
| `remove(key)` / `removePrefix(prefix)` / `clear()` | 登出时清用户相关缓存：key 带用户前缀 + `removePrefix` |
| `load(key, serializer, maxAgeMs, policy, fetch): Flow<AppResult<Cached<T>>>` | 按策略读取，网络成功会写缓存 |

| `CachePolicy` | 行为 |
|---|---|
| `CACHE_FIRST` | 缓存未过期 → 只发缓存；否则请求网络 |
| `CACHE_THEN_NETWORK` | 有缓存先发（不管是否过期），再发网络结果；网络失败时再发一次 Failure，UI 保留缓存只提示 |
| `NETWORK_ONLY` | 只请求网络，成功后写缓存 |

## 用法示例
```kotlin
// domain
fun vehicleStatus(vin: String) = core.cache.load("vehicle:$vin", VehicleStatus.serializer(), maxAgeMs = 60_000) {
    http.get<VehicleStatus>("/vehicles/$vin/status")
}
// 页面
LaunchedEffect(vin) {
    graph.vehicleRepository.vehicleStatus(vin).collect { r ->
        r.onSuccess { status = it.value; fromCache = it.fromCache }.onFailure { if (status == null) error = it }
    }
}
```

## 测试
`FoundationTest`：三种策略、过期判断（`FixedClock`）、网络失败回落。

## 注意
时间统一用注入的 `AppClock`；缓存数据要可序列化（`@Serializable`）；不要缓存 token 等敏感数据。
