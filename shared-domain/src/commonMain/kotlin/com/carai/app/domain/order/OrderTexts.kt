package com.carai.app.domain.order

import com.carai.app.core.i18n.text

internal object OrderTexts {
    val nameRequired by text(zh = "请填写收货人", en = "Enter the recipient's name")
    val invalidPhone by text(zh = "请填写正确的手机号", en = "Enter a valid phone number")
    val invalidAddress by text(zh = "请填写详细地址", en = "Enter the full address")
    val invalidQuantity by text(zh = "数量不正确", en = "Invalid quantity")
    val cancelUnpaidOnly by text(zh = "只有待付款的订单可以取消", en = "Only unpaid orders can be cancelled")
    val confirmShippedOnly by text(zh = "只有待收货的订单可以确认收货", en = "Only shipped orders can be confirmed")
}
