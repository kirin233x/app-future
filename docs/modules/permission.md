# 权限 `core.permission`

## 职责
统一的运行时权限查询 / 申请，屏蔽三端差异，结果归一成 5 种状态。

## 入口
`graph.core.permissions`（`PermissionManager`）。定位模块内部已自动申请定位权限。

## 对外接口

| 类型 | 取值 |
|---|---|
| `Permission` | `CAMERA` / `MICROPHONE` / `LOCATION` / `PHOTOS` / `NOTIFICATIONS`（`id`、`label`） |
| `PermissionStatus` | `GRANTED` / `DENIED`（可再次申请）/ `PERMANENTLY_DENIED`（需去设置）/ `NOT_DETERMINED` / `RESTRICTED`；`isGranted` |

| PermissionManager 方法 | 说明 |
|---|---|
| `suspend status(p): PermissionStatus` | 只查询 |
| `suspend isGranted(p): Boolean` | |
| `suspend require(p): AppResult<Unit>` | 已授权直接成功；否则申请；失败返回 `AppError.PermissionDenied(permission, permanent)` |
| `suspend requestAll(vararg p): Map<Permission, PermissionStatus>` | 批量申请 |
| `openAppSettings()` | 打开本 App 的系统设置页 |

SPI：`interface PermissionService { suspend status(p); suspend request(p); openAppSettings() }`

## 用法示例
```kotlin
scope.launch {
    when (val r = graph.core.permissions.require(Permission.CAMERA)) {
        is AppResult.Success -> openScanner()
        is AppResult.Failure -> {
            val e = r.error as? AppError.PermissionDenied
            if (e?.permanent == true && overlay.confirm("相机权限已关闭", "请到设置中开启", confirmText = "去设置")) {
                graph.core.permissions.openAppSettings()
            }
        }
    }
}
```

## 原生实现与配置
| 端 | 实现 | 需要的配置 |
|---|---|---|
| Android | `KRPermissionModule.kt`：`ActivityCompat.requestPermissions`，结果由 `KuiklyRenderActivity.onRequestPermissionsResult` → `PermissionDispatcher` 回传 | `AndroidManifest.xml` 声明权限 |
| iOS | `KRPermissionModule.m`：AVCaptureDevice / PHPhotoLibrary / CLLocationManager / UNUserNotificationCenter | `Info.plist` 用途说明（`NS*UsageDescription`） |
| 鸿蒙 | `KRPermissionModule.ets`：`abilityAccessCtrl.requestPermissionsFromUser`，已拒绝时 `requestPermissionOnSetting` 二次弹窗；通知走 `notificationManager` | `module.json5` 的 `requestPermissions`（含 reason / usedScene） |

平台差异：
- iOS 拒绝后系统不再弹窗，`DENIED` 一律报为 `PERMANENTLY_DENIED`。
- Android 13 以下通知无需申请，只能查询开关。
- 相册：Android 13 起是照片和视频两个权限，14 起、iOS 14 起用户可以只允许一部分，这时也算 `GRANTED`，有没有受限看 `MediaAlbums.limited`。
- 鸿蒙相册推荐系统 Picker 免授权，`PHOTOS` 恒为 `GRANTED`。
- 新增权限类型：`Permission` 枚举加一项 → 三端 Module 的映射各加一项 → 补声明。

## 测试
`FakePermissionService(statuses, grantOnRequest)`；见 `CapabilityTest.permissionsAndLocation`。
