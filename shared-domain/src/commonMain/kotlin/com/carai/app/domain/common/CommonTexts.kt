package com.carai.app.domain.common

import com.carai.app.core.i18n.text

/** 几个模块都用到的文案 */
internal object CommonTexts {
    fun maxLength(max: Int) = text(zh = "最多 $max 字", en = "Up to $max characters").value
    fun maxImages(max: Int) = text(zh = "最多 $max 张图片", en = "Up to $max images").value
    val submitting by text(zh = "正在提交，请稍候", en = "Submitting, please wait")
    val vehicleTimeout by text(zh = "车辆响应超时，请稍后查看车况", en = "The vehicle didn't respond in time. Check its status later.")
    val noVehicle by text(zh = "请先绑定车辆", en = "Add a vehicle first")
}
