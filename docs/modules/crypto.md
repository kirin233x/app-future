# 加解密 `core.crypto`

## 职责
- **摘要**（纯 Kotlin，三端一致、可单测）：MD5、SHA-1、SHA-256、HMAC-SHA256。
- **对称 / 非对称加密**（原生系统实现）：AES-GCM、AES-CBC、RSA 公钥加密（PKCS#1 v1.5）、安全随机数。

## 入口
- 摘要：`Digest`（object，直接调用）
- 加密：`graph.core.crypto`（`Crypto`）

## 对外接口

### Digest
| 方法 | 说明 |
|---|---|
| `md5(bytes) / sha1(bytes) / sha256(bytes): ByteArray` | |
| `hmacSha256(key, data): ByteArray` | |
| `md5Hex(text) / sha1Hex(text) / sha256Hex(text) / hmacSha256Hex(key, text): String` | UTF-8 文本 → 小写 hex |

### Crypto（返回 `AppResult<String>`，数据均为 Base64）
| 方法 | 说明 |
|---|---|
| `generateAesKey(bits = 256): String` | 随机 AES 密钥（Base64） |
| `aesGcmEncrypt(plain, keyBase64)` | 输出 `Base64(iv[12] ‖ 密文 ‖ tag[16])`，iv 自动随机 |
| `aesGcmDecrypt(encryptedBase64, keyBase64)` | 上一步的逆操作 |
| `aesCbcEncrypt(plain, keyBase64, ivBase64)` / `aesCbcDecrypt(...)` | PKCS7 填充，兼容老接口 |
| `rsaEncrypt(plain, publicKey)` | publicKey 支持 PEM（`-----BEGIN PUBLIC KEY-----`）或 Base64 的 X.509 SPKI DER |
| `randomBytes(size): ByteArray` | 密码学安全随机数 |

辅助：`Pem.decode(pem)`、`Pem.spkiToPkcs1(der)`、`Codec.base64Encode / base64Decode / hex`。

SPI：`interface CipherService { aesEncrypt(mode, key, iv, plain); aesDecrypt(...); rsaEncrypt(spki, plain); randomBytes(size) }`

## 用法示例
```kotlin
val crypto = graph.core.crypto
val key = crypto.generateAesKey()
val enc = crypto.aesGcmEncrypt("敏感数据", key).getOrNull()
val dec = enc?.let { crypto.aesGcmDecrypt(it, key).getOrNull() }

// 登录密码 RSA 加密后提交
val cipherText = crypto.rsaEncrypt(password, SERVER_PUBLIC_KEY_PEM)

// 接口签名
val sign = Digest.hmacSha256Hex(appSecret, "$timestamp$nonce$body")
```

## 原生实现
| 端 | AES-GCM | AES-CBC | RSA | 随机数 |
|---|---|---|---|---|
| Android `KRCryptoModule.kt` | javax.crypto `AES/GCM/NoPadding` | `AES/CBC/PKCS5Padding` | `RSA/ECB/PKCS1Padding` | SecureRandom |
| iOS `KRCryptoModule.m` + `Swift/KRCryptoHelper.swift` | CryptoKit | CommonCrypto | Security（用 PKCS#1 公钥） | SecRandomCopyBytes |
| 鸿蒙 `KRCryptoModule.ets` | cryptoFramework（tag 单独返回，已拼接） | `AESxxx\|CBC\|PKCS7` | `RSA\|PKCS1` | createRandom |

三端约定：GCM 密文 = 密文 ‖ 16 字节 tag，所以任一端加密的数据其他端都能解。

## 注意
- 密钥不要硬编码在代码里；服务端下发或用设备安全存储。
- RSA PKCS#1 单次明文长度上限 = 密钥字节数 − 11（2048 位为 245 字节）。

## 测试
`CapabilityTest.digestVectors`（NIST / RFC 4231 标准向量）。原生加密在「工具箱 → 安全」页面验证。
