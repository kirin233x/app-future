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
| `isSensitiveKey(key)` | key 是否敏感（包含匹配、忽略大小写：password、token、secret、authorization、cookie、apikey、idcard、bankcard、cvv…，见 `sensitiveKeys`） |
| `maskJson(element)` | 敏感 key 的值 → `***`，其他字符串值走 `maskText` |
| `maskHeaders(headers)` | 敏感 header（Authorization / Cookie 等）→ `***`，自己打印 header 时使用 |

扩展函数：`"13812345678".maskPhone()`、`str.maskMiddle(3, 4)`。

## 已自动接入
- `Log`：所有日志输出前 `maskText`（`Log.maskSensitive` 控制）。
- `LoggingInterceptor`：请求 / 响应 body 先 `maskJson` 再 `maskText`；header 不打印。

## 扩展
新增敏感字段名：`Masker.sensitiveKeys += "plateno"`（启动时设置，小写，包含匹配）。
