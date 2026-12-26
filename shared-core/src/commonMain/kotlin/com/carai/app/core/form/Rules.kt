package com.carai.app.core.form

import com.carai.app.core.i18n.i18n
import com.carai.app.core.util.Validators

/** 一条校验规则：通过返回 null，不通过返回给用户看的文案 */
fun interface Rule<in T> {
    fun check(value: T): String?
}

/** 必填规则。单独成类是为了让表单能据此显示星号 */
class RequiredRule(private val message: String) : Rule<Any?> {
    override fun check(value: Any?): String? = if (isEmptyValue(value)) message else null
}

/** 空值：null、空白字符串、空集合 */
fun isEmptyValue(value: Any?): Boolean = when (value) {
    null -> true
    is CharSequence -> value.isBlank()
    is Collection<*> -> value.isEmpty()
    is Map<*, *> -> value.isEmpty()
    else -> false
}

/** 依次执行，返回第一条错误；全部通过返回 null */
fun <T> Iterable<Rule<T>>.firstError(value: T): String? = firstNotNullOfOrNull { it.check(value) }

/**
 * 内置规则。除 [required] / [checked] / [custom] 外，**空值一律通过**：「选填，但填了就要合法」不需要特殊处理，必填时再加一条 [required]。
 * ```
 * listOf(Rules.required("请输入手机号"), Rules.mobile()).firstError(phone)
 * ```
 */
object Rules {
    fun required(message: String = i18n("core_required")): Rule<Any?> = RequiredRule(message)

    /** 必须勾选（同意协议） */
    fun checked(message: String = i18n("core_must_check")): Rule<Boolean> = Rule { if (it) null else message }

    fun length(min: Int = 0, max: Int = Int.MAX_VALUE, message: String? = null): Rule<String> = text {
        val n = it.trim().length
        when {
            n in min..max -> null
            message != null -> message
            max == Int.MAX_VALUE -> i18n("core_min_length", min)
            min == max -> i18n("core_exact_length", min)
            min <= 0 -> i18n("core_max_length", max)
            else -> i18n("core_length_range", min, max)
        }
    }

    fun regex(regex: Regex, message: String = i18n("core_invalid_format")): Rule<String> = format(message) { regex.matches(it) }
    fun mobile(message: String = i18n("core_invalid_phone")): Rule<String> = format(message) { Validators.isMobile(it) }
    fun email(message: String = i18n("core_invalid_email")): Rule<String> = format(message) { Validators.isEmail(it) }
    fun plate(message: String = i18n("core_invalid_plate")): Rule<String> = format(message) { Validators.isPlate(it) }
    fun vin(message: String = i18n("core_invalid_vin"), strict: Boolean = false): Rule<String> = format(message) { Validators.isVin(it, strict) }
    fun idCard(message: String = i18n("core_invalid_id_card")): Rule<String> = format(message) { Validators.isIdCard(it) }

    /** 文本形式的数字，且在 [min]..[max] 内 */
    fun number(min: Double? = null, max: Double? = null, message: String? = null): Rule<String> = text {
        val n = it.trim().toDoubleOrNull()
        when {
            n == null -> message ?: i18n("core_not_a_number")
            min != null && n < min -> message ?: i18n("core_min_value", plain(min))
            max != null && n > max -> message ?: i18n("core_max_value", plain(max))
            else -> null
        }
    }

    /** 已选数量（图片、标签） */
    fun count(min: Int = 0, max: Int = Int.MAX_VALUE, message: String? = null): Rule<Collection<*>> = Rule {
        when {
            it.isEmpty() || it.size in min..max -> null
            message != null -> message
            it.size < min -> i18n("core_min_choices", min)
            else -> i18n("core_max_choices", max)
        }
    }

    /** 与另一项一致（确认密码）。[other] 每次校验时读取，所以拿到的总是最新值 */
    fun <T> sameAs(message: String = i18n("core_entries_differ"), other: () -> T): Rule<T> = Rule { if (isEmptyValue(it) || it == other()) null else message }

    /** 自定义：[valid] 返回 true 为通过。空值也会进来 */
    fun <T> custom(message: String, valid: (T) -> Boolean): Rule<T> = Rule { if (valid(it)) null else message }

    private fun format(message: String, valid: (String) -> Boolean) = text { if (valid(it)) null else message }
    private fun text(check: (String) -> String?): Rule<String> = Rule { if (it.isBlank()) null else check(it) }
    private fun plain(v: Double) = if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()
}
