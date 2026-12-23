package com.carai.app.core.util

import kotlinx.datetime.LocalDate

/**
 * 常用格式校验（只判断格式，不含文案）；表单里用 [com.carai.app.core.form.Rules]。
 * ⚠️ 正则在 Android 上由 ICU 引擎执行，比 JVM 严格：`]`、`}` 必须转义，否则类初始化即崩溃（白屏）。
 */
object Validators {
    private val CN_MOBILE = Regex("""^1[3-9]\d{9}$""")
    private val EMAIL = Regex("""^[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}$""")
    private val SMS_CODE = Regex("""^\d{4,8}$""")
    private const val PROVINCES = "京津沪渝冀豫云辽黑湘皖鲁新苏浙赣鄂桂甘晋蒙陕吉闽贵粤青藏川宁琼"
    // 车牌字母不含 I、O；末位可以是挂 / 学 / 警 / 港 / 澳
    private val PLATE = Regex("^[$PROVINCES][A-HJ-NP-Z][A-HJ-NP-Z0-9]{4}[A-HJ-NP-Z0-9挂学警港澳]$")
    // 新能源 8 位：小型车第三位是 A–K 的字母，大型车末位是
    private val PLATE_NEW_ENERGY = Regex("^[$PROVINCES][A-HJ-NP-Z](?:[A-HJK][A-HJ-NP-Z0-9]\\d{4}|\\d{5}[A-HJK])$")
    private val VIN = Regex("""^[A-HJ-NPR-Z0-9]{17}$""")
    private val ID_CARD = Regex("""^[1-9]\d{16}[0-9X]$""")
    private val ID_WEIGHTS = intArrayOf(7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2)
    private const val ID_CHECKS = "10X98765432"
    private val VIN_WEIGHTS = intArrayOf(8, 7, 6, 5, 4, 3, 2, 10, 0, 9, 8, 7, 6, 5, 4, 3, 2)
    private const val VIN_LETTERS = "ABCDEFGHJKLMNPRSTUVWXYZ"
    private const val VIN_VALUES = "12345678123457923456789"

    fun isMobile(value: String): Boolean = CN_MOBILE.matches(value.trim())
    fun isEmail(value: String): Boolean = EMAIL.matches(value.trim())
    fun isSmsCode(value: String, length: Int = 6): Boolean = SMS_CODE.matches(value) && value.length == length

    /** 中国大陆车牌（普通 7 位、新能源 8 位），不区分大小写 */
    fun isPlate(value: String): Boolean = value.trim().uppercase().let { PLATE.matches(it) || PLATE_NEW_ENERGY.matches(it) }

    /** 17 位车架号（不含 I / O / Q）。[strict] = true 时再核对第 9 位校验码（部分进口车不满足，默认不查） */
    fun isVin(value: String, strict: Boolean = false): Boolean {
        val v = value.trim().uppercase()
        if (!VIN.matches(v)) return false
        if (!strict) return true
        val sum = v.indices.sumOf { i -> vinDigit(v[i]) * VIN_WEIGHTS[i] }
        return v[8] == "0123456789X"[sum % 11]
    }

    /** 18 位身份证：格式、出生日期、校验码 */
    fun isIdCard(value: String): Boolean {
        val v = value.trim().uppercase()
        if (!ID_CARD.matches(v)) return false
        val birthday = runCatching { LocalDate(v.substring(6, 10).toInt(), v.substring(10, 12).toInt(), v.substring(12, 14).toInt()) }
        if (birthday.isFailure) return false
        return v[17] == ID_CHECKS[ID_WEIGHTS.indices.sumOf { (v[it] - '0') * ID_WEIGHTS[it] } % 11]
    }

    private fun vinDigit(c: Char): Int = if (c in '0'..'9') c - '0' else VIN_VALUES[VIN_LETTERS.indexOf(c)] - '0'
}
