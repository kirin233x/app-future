package com.carai.app.ui.mall

import com.carai.app.core.i18n.text

internal object MallTexts {
    val noSavedProducts by text(zh = "还没有收藏商品", en = "No saved products")
    val emptyCategory by text(zh = "该分类暂无商品", en = "No products in this category")
    val loadFailedTapToRetry by text(zh = "首页加载失败，点击重试", en = "Couldn't load. Tap to retry.")
    val productDetails by text(zh = "商品详情", en = "Product details")
    val shareTitle by text(zh = "CarAI 精选", en = "CarAI Shop")
    fun fitsVehicle(vehicle: String) = text(zh = "适配你的「$vehicle」", en = "Fits your “$vehicle”").value
    fun notFitVehicle(vehicle: String, models: String) = text(zh = "不适配你的「$vehicle」，适用于 $models", en = "Doesn't fit your “$vehicle”. Made for $models").value
    val options by text(zh = "规格", en = "Options")
    fun selectedSpec(spec: String, count: Int) = text(zh = "已选：$spec × $count", en = "Selected: $spec × $count").value
    val quantity by text(zh = "数量", en = "Quantity")
    val reviews by text(zh = "商品评价", en = "Reviews")
    val noReviews by text(zh = "暂无评价", en = "No reviews yet")
    fun reviewCount(count: String) = text(zh = "商品评价 $count", en = "Reviews $count").value
    fun ratingScore(rating: Float) = text(zh = "$rating 分", en = "$rating").value
    val buyNow by text(zh = "立即购买", en = "Buy now")
    val reviewPosted by text(zh = "评价已发布", en = "Review posted")
    val rating by text(zh = "打分", en = "Rating")
    val ratingHint by text(zh = "点星星打分", en = "Tap a star to rate")
    val review by text(zh = "评价", en = "Review")
    val reviewHint by text(zh = "选填，说说质量、安装和使用感受", en = "Optional: quality, installation, how it feels to use")
    val postAnonymously by text(zh = "匿名评价", en = "Post anonymously")
    val anonymousHint by text(zh = "其他人看不到你的头像和昵称", en = "Others won't see your photo or nickname")
    val reviewed by text(zh = "已评价", en = "Reviewed")
    val terrible by text(zh = "很差", en = "Terrible")
    val poor by text(zh = "较差", en = "Poor")
    val fair by text(zh = "一般", en = "Fair")
    val good by text(zh = "满意", en = "Good")
    val excellent by text(zh = "非常满意", en = "Excellent")
    val noWrittenReview by text(zh = "没有填写文字评价", en = "No written review")
    val defaultSpec by text(zh = "默认", en = "Default")
}
