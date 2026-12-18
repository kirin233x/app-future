package com.carai.app.core.mask

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 脱敏模块。三类用法：
 * 1. 展示脱敏：`Masker.phone("13812345678")` → `138****5678`
 * 2. 日志脱敏：`Masker.maskText(任意文本)` 自动识别手机号 / 身份证 / 银行卡 / 邮箱（Log 默认开启）
 * 3. 结构化脱敏：`Masker.maskJson(json)` / `maskHeaders(headers)` 按字段名脱敏 token、password 等
 *
 * 规则可通过 [sensitiveKeys] 扩展；所有方法都是纯函数、线程安全。
 */
object Masker {
    const val MASK = '*'

    /** 按字段名脱敏（大小写不敏感，包含匹配：如 accessToken 命中 token） */
    var sensitiveKeys: Set<String> = setOf(
        "password", "passwd", "pwd", "token", "secret", "authorization", "cookie",
        "apikey", "api_key", "idcard", "id_card", "bankcard", "cvv",
    )

    /** 保留首 [keepStart]、尾 [keepEnd] 位，其余替换为 * */
    fun mask(value: String, keepStart: Int, keepEnd: Int, maskChar: Char = MASK): String {
        if (value.isEmpty()) return value
        if (value.length <= keepStart + keepEnd) return maskChar.toString().repeat(value.length)
        return value.take(keepStart) + maskChar.toString().repeat(value.length - keepStart - keepEnd) + value.takeLast(keepEnd)
    }

    /** 13812345678 → 138****5678 */
    fun phone(value: String): String = if (value.length >= 7) mask(value, 3, 4) else mask(value, 0, 0)

    /** 110101199001011234 → 110***********1234 */
    fun idCard(value: String): String = mask(value, 3, 4)

    /** 6222021234567890123 → 6222***********0123 */
    fun bankCard(value: String): String = mask(value.replace(" ", ""), 4, 4)

    /** zhangsan@example.com → z*******@example.com */
    fun email(value: String): String {
        val at = value.indexOf('@')
        if (at <= 0) return mask(value, 1, 0)
        return mask(value.substring(0, at), 1, 0) + value.substring(at)
    }

    /** 张三 → 张*，欧阳娜娜 → 欧***；英文名保留首字母 */
    fun name(value: String): String = mask(value, 1, 0)

    /** 保留前 6 个字符：广东省深圳市南山区科技园 → 广东省深圳市****** */
    fun address(value: String, keep: Int = 6): String = mask(value, keep, 0)

    /** 车架号保留后 6 位：LSVAU2A37N2123456 → ***********123456 */
    fun vin(value: String): String = mask(value, 0, 6)

    /** 车牌保留前 2 位和最后 1 位：粤B12345 → 粤B****5 */
    fun plate(value: String): String = mask(value, 2, 1)

    // ---------- 自由文本 ----------

    // Android 使用 ICU 正则：字符类里的 - ] } 必须转义
    private val emailRegex = Regex("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}")
    private val idCardRegex = Regex("(?<![0-9])[1-9][0-9]{16}[0-9Xx](?![0-9])")
    private val bankCardRegex = Regex("(?<![0-9])[1-9][0-9]{15,18}(?![0-9])")
    private val phoneRegex = Regex("(?<![0-9])1[3-9][0-9]{9}(?![0-9])")

    /** 自动识别文本中的邮箱、身份证、银行卡、手机号并脱敏（用于日志、错误上报） */
    fun maskText(text: String): String {
        if (text.isEmpty()) return text
        var out = emailRegex.replace(text) { email(it.value) }
        out = idCardRegex.replace(out) { idCard(it.value) }
        out = bankCardRegex.replace(out) { bankCard(it.value) }
        out = phoneRegex.replace(out) { phone(it.value) }
        return out
    }

    fun isSensitiveKey(key: String): Boolean {
        val k = key.lowercase()
        return sensitiveKeys.any { k.contains(it) }
    }

    /** 字段名命中 [sensitiveKeys] 的值整体替换为 ***；其余字符串值走 [maskText] */
    fun maskJson(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> JsonObject(element.mapValues { (k, v) ->
            if (isSensitiveKey(k) && v !is JsonNull) JsonPrimitive("***") else maskJson(v)
        })
        is JsonArray -> JsonArray(element.map { maskJson(it) })
        is JsonPrimitive -> if (element.isString) JsonPrimitive(maskText(element.content)) else element
    }

    fun maskHeaders(headers: Map<String, String>): Map<String, String> =
        headers.mapValues { (k, v) -> if (isSensitiveKey(k)) "***" else v }
}
