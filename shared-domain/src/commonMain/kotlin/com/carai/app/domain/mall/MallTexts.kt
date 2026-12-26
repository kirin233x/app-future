package com.carai.app.domain.mall

import com.carai.app.core.i18n.text

internal object MallTexts {
    val notReviewable by text(zh = "这个订单现在不能评价", en = "This order can't be reviewed now")
    val noRating by text(zh = "请先打分", en = "Please rate first")
    fun maxLength(max: Int) = text(zh = "最多 $max 个字", en = "Up to $max characters").value
}
