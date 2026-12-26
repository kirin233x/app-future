# 敏感操作验证 `graph.verifier`

## 职责
授权用车、解绑、支付这类操作前，向**服务端**证明是本人在操作。开通了指纹验证就按一下指纹，没开通或指纹用不了时用短信验证码。

| 要做什么 | 用哪个 |
|---|---|
| 服务端必须确认是本人（授权用车、解绑、支付、改手机号） | 这里 |
| 只在手机上再确认一次（解锁车门、开后备箱），服务端不核对 | [biometric](biometric.md) |

## 用法
页面里只用一个函数，验证码弹窗、改用短信、提示开通都由它处理：
```kotlin
val verify = rememberVerify(graph)              // ui/common/Verify.kt，前提是已登录
scope.launch {
    val ticket = verify(SensitiveAction.UNBIND_VEHICLE) ?: return@launch   // null：没通过，已经提示过
    vehicleRepository.unbind(vin, ticket.headers)                          // 凭证放请求头
}
```
新操作：在 `SensitiveAction` 加一项 → 页面里先 `verify(..)` → 请求带上 `ticket.headers` → 服务端对应接口检查凭证。

现状：能力已就绪，设置页「指纹 / 面容验证」可以开通和关闭；业务接口还没有要求凭证，等后端支持后逐个接入。

## 过程
```
App                                服务端
 ├─ POST /verifications {action} ──▶ 生成一次性的随机内容 challenge，记下账号和操作
 │◀──────── {id, challenge, phone} ─┤
 │ 按指纹 → 私钥对「id 换行 action 换行 challenge」签名
 ├─ POST /verifications/{id}/device/verify {keyId, signature} ──▶ 用登记的公钥核对
 │◀──────── {value, expiresInSeconds} ─┤ 凭证：只能用一次、只能用于这个操作
 ├─ 敏感接口 + 请求头 X-Verify-Ticket ──▶ 核对凭证
```
短信：`POST /verifications/{id}/sms` 发送，`POST /verifications/{id}/sms/verify {code}` 换凭证。
开通：短信验证通过后，手机新建密钥，`POST /device-keys {verificationId, publicKey, deviceName}` 登记公钥。
关闭：`DELETE /device-keys/{keyId}`。

## 后端要做到
- `challenge` 随机、只能用一次、几分钟内过期；凭证同样只能用一次，并绑定账号和操作。
- 签名算法 SHA256withECDSA（P-256），签名是 DER 的 Base64，公钥是 X.509 SubjectPublicKeyInfo 的 Base64，Java 可以直接用 `KeyFactory` + `Signature` 核对。
- 登记公钥前必须确认 `verificationId` 刚用短信验证通过；不认识的 `keyId` 返回业务码 `40310`，App 会关掉指纹验证并改用短信。
- 短信要限制频率和错误次数。
- 换手机号、改密码、用户在别处移除设备时，作废登记过的公钥。

## 设备密钥 `core.deviceKeys`（`KRDeviceKeyModule`）
| 端 | 私钥放在哪 | 指纹 / 面容有变化时 |
|---|---|---|
| Android | Android Keystore，要求「强」生物识别（部分手机的面容不算） | 新录入后作废 |
| iOS | 安全隔区（Secure Enclave），模拟器不支持 | 增删后都作废 |
| 鸿蒙 | HUKS | 新录入后作废 |

私钥拿不出安全硬件。密钥作废时 App 自动关掉指纹验证、改用短信，用户可以重新开通。每个账号一把，互不影响。协议见 [bridge](bridge.md#krdevicekeymodule异步单次)。

## 测试
`FakeDeviceKeyService`；`VerifyTest`。Mock 不核对签名对不对，和真实后端联调时要专门验证。
