package com.carai.app.ui.benefit

import com.carai.app.core.i18n.text

internal object BenefitTexts {
    val noCoupons by text(zh = "没有优惠券", en = "No coupons")
    fun minSpend(amount: String) = text(zh = "满 $amount 可用", en = "Min. ¥$amount").value
    val noMinimum by text(zh = "无门槛", en = "No minimum")
    val expiringSoon by text(zh = "即将到期 ", en = "Expiring soon ")
    val validUntil by text(zh = "有效期至 ", en = "Valid until ")
    val use by text(zh = "去使用", en = "Use")
    fun earnedOf(earned: Int, total: Int) = text(zh = "已获得 $earned / $total", en = "$earned of $total earned").value
    val earned by text(zh = "已获得", en = "Earned")
}
