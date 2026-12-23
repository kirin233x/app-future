package com.carai.app.core.i18n

/** core 自己要展示给用户的文案（目前是通用错误提示） */
interface CoreStrings {
    val networkError: String
    fun serverError(status: Int): String
    fun requestFailed(status: Int): String
    val dataError: String
    val permissionClosed: String
    val permissionRequired: String
    val unknownError: String
    val sessionExpired: String
    val cancelled: String

    companion object {
        val table = StringTable<CoreStrings>(zhHans = Zh, en = En)
        /** 当前语言的文案 */
        val current: CoreStrings get() = table.of(AppLocale.current)
    }

    private object Zh : CoreStrings {
        override val networkError = "网络不太好，请稍后重试"
        override fun serverError(status: Int) = "服务开小差了（$status）"
        override fun requestFailed(status: Int) = "请求失败（$status）"
        override val dataError = "数据异常，请稍后重试"
        override val permissionClosed = "权限已关闭，请在系统设置中开启"
        override val permissionRequired = "需要授权后才能使用该功能"
        override val unknownError = "出错了，请稍后重试"
        override val sessionExpired = "登录已失效，请重新登录"
        override val cancelled = "已取消"
    }

    private object En : CoreStrings {
        override val networkError = "Network is unavailable. Please try again."
        override fun serverError(status: Int) = "Something went wrong on our side ($status)"
        override fun requestFailed(status: Int) = "Request failed ($status)"
        override val dataError = "Unexpected data. Please try again later."
        override val permissionClosed = "Permission is off. Turn it on in system settings."
        override val permissionRequired = "This feature needs your permission."
        override val unknownError = "Something went wrong. Please try again."
        override val sessionExpired = "Your session has expired. Please sign in again."
        override val cancelled = "Cancelled"
    }
}
