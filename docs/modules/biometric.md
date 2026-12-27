# 生物识别 `core.biometric`

## 职责
指纹 / 面容验证：控车敏感操作（解锁、开后备箱）、安装车辆系统、授权用车、支付、查看数字钥匙前的二次确认。只做本地身份确认；需要服务端确认是本人时用 [敏感操作验证](verify.md)。

## 入口
`core.biometric: BiometricAuth`（SPI `BiometricService`，实现 `NativeBiometricService` → `KRBiometricModule`）

## 对外接口
| 方法 / 类型 | 说明 |
|---|---|
| `suspend availability(): BiometricAvailability(available, type, reason)` | `type`：`FINGERPRINT / FACE / NONE`；不可用时 `reason`（`not_enrolled` / `no_hardware` / …） |
| `suspend authenticateIfEnrolled(reason): AppResult<Unit>` | 页面不直接调它，控车、安装车辆系统、授权用车用 [`graph.approver`](verify.md)，否则执行时会被拒绝。没有录入或不支持时直接成功（前面必须有确认弹窗）；被锁、状态不明时失败 |
| `suspend authenticate(reason): AppResult<Unit>` | `reason` 显示在系统弹窗上 |

| 原生 code | `AppError` |
|---|---|
| ok | 成功 |
| cancelled | `Cancelled` |
| failed | `Platform("biometric_failed")` |
| locked | `Platform("biometric_locked")`（多次失败被锁） |
| not_available | `Platform("biometric_unavailable")` |
| 其他 | `Platform("biometric_error")` |

## 用法示例
```kotlin
scope.launch {
    graph.core.biometric.authenticate("验证身份以查看")
        .onSuccess { showPrivateInfo() }
        .onFailure { if (it !is AppError.Cancelled) overlay.toast(it.userMessage) }
}
```

## 原生实现
| 端 | 实现 | 配置 |
|---|---|---|
| Android | `androidx.biometric` `BiometricPrompt`（`BIOMETRIC_WEAK`），宿主 Activity 需是 `FragmentActivity` | `USE_BIOMETRIC` 权限 |
| iOS | `LAContext` `deviceOwnerAuthenticationWithBiometrics` | `NSFaceIDUsageDescription` |
| 鸿蒙 | `@kit.UserAuthenticationKit` `userAuth`（FACE / FINGERPRINT，ATL1） | `ohos.permission.ACCESS_BIOMETRIC` |

## 测试
`FakeBiometricService`；`FoundationTest` 覆盖 code 映射与协议解析。
