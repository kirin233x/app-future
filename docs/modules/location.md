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

### Geo（纯 Kotlin）
| 方法 | 说明 |
|---|---|
| `distanceMeters(from, to)` / `distanceMeters(lat1, lng1, lat2, lng2)` | 球面距离；展示用 `Formats.distance` |
| `bearingDegrees(from, to)` | 方位角，正北 0°，顺时针（寻车箭头） |
| `relativeBearing(bearing, heading)` | 相对手机朝向的角度 -180..180 |
| `directionName(bearing)` | 「东北」等八方位 |

### MapNavigation（唤起第三方地图导航）
| 方法 | 说明 |
|---|---|
| `apps(platform, lat, lng, name): List<MapApp>` | 高德 / 百度 / 腾讯 / Apple 地图（iOS）/ 花瓣地图（Android、鸿蒙）的 scheme，坐标为 GCJ-02 |
| `webFallback(lat, lng, name)` | 都没装时用高德网页导航 |

```kotlin
val apps = MapNavigation.apps(core.device.platform, lat, lng, "CarAI 体验中心").filter { core.system.canOpenUrl(it.url) }
val i = overlay.actionSheet(apps.map { SheetAction(it.name) }, "选择地图") ?: return
core.system.openUrl(apps[i].url)
```
新增地图 App 时，要同时在 Android `AndroidManifest.xml <queries>`、iOS `LSApplicationQueriesSchemes`、鸿蒙 `module.json5 querySchemes` 登记。花瓣地图 scheme 未在真机验证。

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
