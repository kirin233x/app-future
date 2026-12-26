package com.carai.app.core.mask

import com.carai.app.core.json.parseJsonOrNull
import com.carai.app.core.net.Url
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.concurrent.Volatile

/**
 * 脱敏模块。三类用法：
 * 1. 展示脱敏：`Masker.phone("13812345678")` → `138****5678`
 * 2. 日志脱敏：`Masker.maskText(任意文本)` 自动识别手机号 / 身份证 / 银行卡 / 邮箱（Log 默认开启）
 * 3. 按字段脱敏：`maskJson` / `maskHeaders` / `maskQuery`，哪些字段、什么规则见 [MaskField.DEFAULTS]
 */
object Masker {
    const val MASK = '*'

    /** 字段规则表，见 [MaskField.DEFAULTS]；启动时可以追加 */
    @Volatile
    var fields: List<MaskField> = MaskField.DEFAULTS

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

    // ---------- 按字段名 ----------

    /** 字段对应的规则，null = 不需要脱敏 */
    fun ruleFor(key: String): MaskRule? {
        val k = MaskField.normalize(key)
        return fields.firstOrNull { it.matches(k) }?.rule
    }

    fun isSensitiveKey(key: String): Boolean = ruleFor(key) != null

    /** 单个字段：命中规则表按规则，否则走 [maskText] */
    fun maskField(key: String, value: String): String = ruleFor(key)?.mask(value) ?: maskText(value)

    /**
     * 递归脱敏：对象、数组逐层处理，字符串里套的 JSON 也会展开。
     * 命中规则的字段值是对象或数组时：[MaskRule.HIDE] 整体替换，其他规则作用到里面的每个值。
     */
    fun maskJson(element: JsonElement): JsonElement = maskJson(element, null)

    private fun maskJson(element: JsonElement, inherited: MaskRule?): JsonElement = when (element) {
        is JsonNull -> element
        is JsonObject -> JsonObject(element.mapValues { (k, v) ->
            val rule = ruleFor(k) ?: inherited
            if (rule === MaskRule.HIDE && v !is JsonNull) JsonPrimitive(rule.mask("")) else maskJson(v, rule)
        })
        is JsonArray -> JsonArray(element.map { maskJson(it, inherited) })
        is JsonPrimitive -> when {
            inherited != null -> JsonPrimitive(inherited.mask(element.content))
            element.isString -> JsonPrimitive(maskContent(element.content))
            else -> element
        }
    }

    /** 一段内容：是 JSON 就递归脱敏，否则按文本处理 */
    fun maskContent(text: String): String {
        val t = text.trimStart()
        val json = if (t.startsWith("{") || t.startsWith("[")) parseJsonOrNull(text) else null
        return if (json is JsonObject || json is JsonArray) maskJson(json).toString() else maskText(text)
    }

    /** `a=1&token=x` 形式的查询参数或表单 */
    fun maskQuery(query: String): String = query.split('&').joinToString("&") { pair ->
        val key = pair.substringBefore('=')
        if ('=' in pair) "$key=${maskField(Url.decode(key), Url.decode(pair.substringAfter('=')))}" else maskText(pair)
    }

    fun maskUrl(url: String): String =
        maskText(url.substringBefore('?')) + if ('?' in url) "?" + maskQuery(url.substringAfter('?')) else ""

    fun maskHeaders(headers: Map<String, String>): Map<String, String> = headers.mapValues { (k, v) ->
        ruleFor(k)?.mask(v) ?: if ("://" in v) maskUrl(v) else maskText(v)
    }
}
