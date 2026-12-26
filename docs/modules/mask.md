# 脱敏 `core.mask`

## 职责
敏感信息的展示脱敏、日志脱敏、JSON 脱敏。纯 Kotlin，三端一致。

## 对外接口 `object Masker`
| 方法 | 示例 |
|---|---|
| `phone("13812345678")` | `138****5678` |
| `idCard("440301199001011234")` | `440***********1234` |
| `bankCard("6222 0212 3456 1234")` | `6222********1234` |
| `email("alice@example.com")` | `a****@example.com` |
| `name("张三丰")` | `张**` |
| `address("广东省深圳市南山区科技园")` | 保留前 6 位 |
| `vin("LSVAB1234CD567890")` | 只留后 6 位 |
| `plate("粤B12345")` | `粤B****5` |
| `mask(value, keepStart, keepEnd, maskChar = '*')` | 通用 |
| `maskText(text)` | 自动识别文本中的邮箱 / 身份证 / 银行卡 / 手机号 |
| `ruleFor(key)` / `isSensitiveKey(key)` | 字段命中的规则 / 是否命中，见下面的规则表 |
| `maskField(key, value)` | 单个字段：命中规则表按规则，否则走 `maskText` |
| `maskJson(element)` | **递归**脱敏：对象、数组逐层处理，字符串里套的 JSON 也会展开 |
| `maskContent(text)` | 是 JSON 就递归脱敏，否则按文本 |
| `maskQuery("a=1&token=x")` / `maskUrl(url)` | 查询参数、表单 |
| `maskHeaders(headers)` | 请求头 |

扩展函数：`"13812345678".maskPhone()`、`str.maskMiddle(3, 4)`。

## 字段规则表 `MaskField.DEFAULTS`（`core/mask/MaskRule.kt`）
**哪些字段要脱敏、用什么规则，都在这一张表里。** 字段名忽略大小写、下划线和短横线（`id_card` = `idCard`）。

| 字段 | 规则 | 结果 |
|---|---|---|
| password / token / secret / authorization / cookie / apikey / accesskey / signature…（包含即命中，如 `refreshToken`） | `HIDE` | `***` |
| ak / sk / sign / smscode / captcha（必须相同） | `HIDE` | `***` |
| idcard / bankcard / cvv | `HIDE` | `***` |
| phone / mobile / tel | `PHONE` | `138****5678` |
| email · realname · address | `EMAIL` `NAME` `ADDRESS` | 见上表 |
| vin · plate | `VIN` `PLATE` | 见上表 |
| lat / lng / latitude / longitude | `COORDINATE` | `22.5***` |

加一个字段：在 `DEFAULTS` 里加一行；自定义规则写 `MaskRule.keep(2, 2)` 或 `MaskRule { v -> ... }`：
```kotlin
MaskField("orderNo", rule = MaskRule.keep(2, 2))                 // 名字相同才算
MaskField("ticket", rule = MaskRule.HIDE, contains = true)       // 名字包含就算
```
字段值是对象或数组时：`HIDE` 整体替换，其他规则作用到里面每个值。短名字不要用 `contains`，会误伤。

## 已自动接入
- `Log`：所有日志输出前 `maskText`（`Log.maskSensitive` 控制）。
- 网络日志：查询参数、请求头、请求体、响应体都按规则表脱敏；调试包可关闭，见 [network.md](network.md#请求日志)。关闭只影响控制台，内存日志（会随反馈上传）和崩溃轨迹始终脱敏。

## 局限
按字段名判断：服务端用了表里没有的字段名（如用 `code` 传短信验证码）不会被识别，接口联调时看一眼日志，漏了就加进表里。
