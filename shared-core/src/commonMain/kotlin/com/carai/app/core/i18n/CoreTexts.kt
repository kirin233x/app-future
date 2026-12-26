package com.carai.app.core.i18n

/** core 自己要展示给用户的文案：通用错误提示、表单校验、系统能力失败的原因 */
internal object CoreTexts {
    val networkError by text(zh = "网络不太好，请稍后重试", en = "Network is unavailable. Please try again.")
    fun serverError(status: Int) = text(zh = "服务开小差了（$status）", en = "Something went wrong on our side ($status)").value
    fun requestFailed(status: Int) = text(zh = "请求失败（$status）", en = "Request failed ($status)").value
    val dataError by text(zh = "数据异常，请稍后重试", en = "Unexpected data. Please try again later.")
    val permissionClosed by text(zh = "权限已关闭，请在系统设置中开启", en = "Permission is off. Turn it on in system settings.")
    val permissionRequired by text(zh = "需要授权后才能使用该功能", en = "This feature needs your permission.")
    val unknownError by text(zh = "出错了，请稍后重试", en = "Something went wrong. Please try again.")
    val sessionExpired by text(zh = "登录已失效，请重新登录", en = "Your session has expired. Please sign in again.")
    val cancelled by text(zh = "已取消", en = "Cancelled")
    val notVerified by text(zh = "验证未通过", en = "Verification failed")
    val tooManyAttempts by text(zh = "验证失败次数过多，请稍后再试", en = "Too many failed attempts. Try again later.")
    val biometricNotSetUp by text(zh = "设备未开启指纹或面容", en = "Fingerprint or face unlock isn't set up on this device")
    val verificationFailed by text(zh = "验证失败", en = "Verification failed")
    val required by text(zh = "此项必填", en = "This field is required")
    val mustCheck by text(zh = "请先勾选", en = "Please tick the box first")
    fun minLength(min: Int) = text(zh = "至少 $min 个字", en = "At least $min characters").value
    fun exactLength(min: Int) = text(zh = "需要 $min 个字", en = "Must be $min characters").value
    fun maxLength(max: Int) = text(zh = "最多 $max 个字", en = "Up to $max characters").value
    fun lengthRange(min: Int, max: Int) = text(zh = "长度为 $min–$max 个字", en = "Must be $min–$max characters").value
    val invalidFormat by text(zh = "格式不正确", en = "Invalid format")
    val invalidPhone by text(zh = "请输入正确的手机号", en = "Enter a valid phone number")
    val invalidEmail by text(zh = "请输入正确的邮箱", en = "Enter a valid email")
    val invalidPlate by text(zh = "请输入正确的车牌号", en = "Enter a valid plate number")
    val invalidVin by text(zh = "请输入 17 位车架号", en = "Enter the 17-character VIN")
    val invalidIdCard by text(zh = "请输入正确的身份证号", en = "Enter a valid ID number")
    val notANumber by text(zh = "请输入数字", en = "Enter a number")
    fun minValue(min: String) = text(zh = "不能小于 $min", en = "Must be at least $min").value
    fun maxValue(max: String) = text(zh = "不能大于 $max", en = "Must be at most $max").value
    fun minChoices(min: Int) = text(zh = "至少选择 $min 项", en = "Choose at least $min").value
    fun maxChoices(max: Int) = text(zh = "最多选择 $max 项", en = "Choose at most $max").value
    val entriesDiffer by text(zh = "两次输入不一致", en = "The two entries don't match")
    val directions by text(zh = "北,东北,东,东南,南,西南,西,西北", en = "N,NE,E,SE,S,SW,W,NW")
    val locationFailed by text(zh = "定位失败", en = "Couldn't get your location")
    val locationTimeout by text(zh = "定位超时，请到开阔地带重试", en = "Locating timed out. Try again in an open area.")
    val locationOff by text(zh = "系统定位服务未开启", en = "Location services are off")
    val locationUnavailable by text(zh = "暂时无法获取位置", en = "Location is not available right now")
    val amap by text(zh = "高德地图", en = "Amap")
    val baiduMaps by text(zh = "百度地图", en = "Baidu Maps")
    val tencentMaps by text(zh = "腾讯地图", en = "Tencent Maps")
    val appleMaps by text(zh = "Apple 地图", en = "Apple Maps")
    val petalMaps by text(zh = "花瓣地图", en = "Petal Maps")
    val pickImagesFailed by text(zh = "选择图片失败", en = "Couldn't pick images")
    val saveFailed by text(zh = "保存失败", en = "Couldn't save")
    val pushUnavailable by text(zh = "推送不可用", en = "Push is unavailable")
    val pushNotConfigured by text(zh = "未接入推送", en = "Push isn't set up")
    val unsupported by text(zh = "当前系统不支持", en = "Not supported on this system")
    val pageUnavailable by text(zh = "页面暂不可用", en = "This page isn't available")
    val scanFailed by text(zh = "扫码失败", en = "Couldn't scan")
    val timedOut by text(zh = "操作超时，请稍后查看结果", en = "Timed out. Check the result later.")
}
