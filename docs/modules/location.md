# 定位 `core.location`

## 职责
获取当前位置：自动申请权限 → 原生定位（统一 WGS84）→ 坐标系转换（GCJ-02 / BD-09）→ 错误归一化。

## 入口
`graph.core.location`（`LocationService`）。

## 对外接口

| 方法 / 类型 | 说明 |
|---|---|
| `suspend current(options = LocationOptions()): AppResult<Location>` | 获取位置 |
| `lastLocation: Location?` | 最近一次成功结果 |
| `LocationOptions(accuracy = BALANCED, timeoutMs = 10000, maxCacheAgeMs = 60000, coordType = GCJ02)` | `maxCacheAgeMs` 内的系统缓存位置直接返回 |
| `LocationAccuracy` | `HIGH`（GPS）/ `BALANCED` / `LOW` |
| `Location(latitude, longitude, accuracy, altitude, speed, timeMillis, coordType)` | |
| `CoordType` | `WGS84`（GPS 原始）/ `GCJ02`（高德、腾讯、苹果国内）/ `BD09`（百度） |

失败时 `AppError`：`PermissionDenied`，或 `Platform(code = "location_timeout" / "location_disabled" / "location_unavailable" / "location_denied")`，`userMessage` 已是中文。

### CoordinateConverter（纯 Kotlin）
| 方法 | 说明 |
|---|---|
| `convert(location, target)` | 任意坐标系互转 |
| `wgs84ToGcj02 / gcj02ToWgs84 / gcj02ToBd09 / bd09ToGcj02(lat, lng)` | 返回 `Pair(lat, lng)`；境外坐标不偏移 |
| `distanceMeters(lat1, lng1, lat2, lng2)` | 球面距离 |
| `outOfChina(lat, lng)` | |

## 用法示例
```kotlin
scope.launch {
    graph.core.location.current(LocationOptions(accuracy = LocationAccuracy.HIGH))
        .onSuccess { showOnMap(it.latitude, it.longitude) }   // GCJ-02，可直接给高德 / 腾讯地图
        .onFailure { overlay.toast(it.userMessage) }
}
```

## 原生实现
| 端 | 实现 |
|---|---|
| Android | `KRLocationModule.kt`：系统 `LocationManager`（GPS / Network） |
| iOS | `KRLocationModule.m`：`CLLocationManager.requestLocation` |
| 鸿蒙 | `KRLocationModule.ets`：`geoLocationManager.getCurrentLocation` |

需要逆地理编码、更高精度或室内定位时，可把原生实现换成高德 / 腾讯定位 SDK，**协议不变**（仍返回 WGS84，或在协议里扩展 `coordType` 字段）。

## 测试
`FakeLocationProvider(location, error)`；见 `CapabilityTest.permissionsAndLocation`、`coordinateConversionRoundTrip`。
