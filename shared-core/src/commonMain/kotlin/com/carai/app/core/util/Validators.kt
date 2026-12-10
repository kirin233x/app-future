package com.carai.app.core.util

/**
 * 常用校验。⚠️ 正则在 Android 上由 ICU 引擎执行，比 JVM 严格：`]`、`}` 必须转义，否则类初始化即崩溃（白屏）。
 */
object Validators {
    private val CN_MOBILE = Regex("""^1[3-9]\d{9}$""")
    private val EMAIL = Regex("""^[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}$""")
    private val SMS_CODE = Regex("""^\d{4,8}$""")

    fun isMobile(value: String): Boolean = CN_MOBILE.matches(value.trim())
    fun isEmail(value: String): Boolean = EMAIL.matches(value.trim())
    fun isSmsCode(value: String, length: Int = 6): Boolean = SMS_CODE.matches(value) && value.length == length
}
