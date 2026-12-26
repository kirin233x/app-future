package com.carai.app.core.form

import com.carai.app.core.i18n.tr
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
    fun required(message: String = tr("此项必填", "This field is required")): Rule<Any?> = RequiredRule(message)

    /** 必须勾选（同意协议） */
    fun checked(message: String = tr("请先勾选", "Please tick the box first")): Rule<Boolean> = Rule { if (it) null else message }

    fun length(min: Int = 0, max: Int = Int.MAX_VALUE, message: String? = null): Rule<String> = text {
        val n = it.trim().length
        when {
            n in min..max -> null
            message != null -> message
            max == Int.MAX_VALUE -> tr("至少 $min 个字", "At least $min characters")
            min == max -> tr("需要 $min 个字", "Must be $min characters")
            min <= 0 -> tr("最多 $max 个字", "Up to $max characters")
            else -> tr("长度为 $min–$max 个字", "Must be $min–$max characters")
        }
    }

    fun regex(regex: Regex, message: String = tr("格式不正确", "Invalid format")): Rule<String> = format(message) { regex.matches(it) }
    fun mobile(message: String = tr("请输入正确的手机号", "Enter a valid phone number")): Rule<String> = format(message) { Validators.isMobile(it) }
    fun email(message: String = tr("请输入正确的邮箱", "Enter a valid email")): Rule<String> = format(message) { Validators.isEmail(it) }
    fun plate(message: String = tr("请输入正确的车牌号", "Enter a valid plate number")): Rule<String> = format(message) { Validators.isPlate(it) }
    fun vin(message: String = tr("请输入 17 位车架号", "Enter the 17-character VIN"), strict: Boolean = false): Rule<String> = format(message) { Validators.isVin(it, strict) }
    fun idCard(message: String = tr("请输入正确的身份证号", "Enter a valid ID number")): Rule<String> = format(message) { Validators.isIdCard(it) }

    /** 文本形式的数字，且在 [min]..[max] 内 */
    fun number(min: Double? = null, max: Double? = null, message: String? = null): Rule<String> = text {
        val n = it.trim().toDoubleOrNull()
        when {
            n == null -> message ?: tr("请输入数字", "Enter a number")
            min != null && n < min -> message ?: tr("不能小于 ${plain(min)}", "Must be at least ${plain(min)}")
            max != null && n > max -> message ?: tr("不能大于 ${plain(max)}", "Must be at most ${plain(max)}")
            else -> null
        }
    }

    /** 已选数量（图片、标签） */
    fun count(min: Int = 0, max: Int = Int.MAX_VALUE, message: String? = null): Rule<Collection<*>> = Rule {
        when {
            it.isEmpty() || it.size in min..max -> null
            message != null -> message
            it.size < min -> tr("至少选择 $min 项", "Choose at least $min")
            else -> tr("最多选择 $max 项", "Choose at most $max")
        }
    }

    /** 与另一项一致（确认密码）。[other] 每次校验时读取，所以拿到的总是最新值 */
    fun <T> sameAs(message: String = tr("两次输入不一致", "The two entries don't match"), other: () -> T): Rule<T> = Rule { if (isEmptyValue(it) || it == other()) null else message }

    /** 自定义：[valid] 返回 true 为通过。空值也会进来 */
    fun <T> custom(message: String, valid: (T) -> Boolean): Rule<T> = Rule { if (valid(it)) null else message }

    private fun format(message: String, valid: (String) -> Boolean) = text { if (valid(it)) null else message }
    private fun text(check: (String) -> String?): Rule<String> = Rule { if (it.isBlank()) null else check(it) }
    private fun plain(v: Double) = if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()
}
