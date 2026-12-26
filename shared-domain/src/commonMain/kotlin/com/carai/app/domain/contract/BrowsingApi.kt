package com.carai.app.domain.contract

import com.carai.app.core.i18n.tr
import com.carai.app.core.json.SafeEnumSerializer
import kotlinx.serialization.Serializable

enum class ViewedKind(val id: String, private val zh: String, private val en: String) {
    POST("post", "帖子", "Post"), PRODUCT("product", "商品", "Product");

    val title: String get() = tr(zh, en)


    object Safe : SafeEnumSerializer<ViewedKind>("ViewedKind", entries, POST, { it.id })
}

/** 看过的内容，只留列表要显示的；价格、点赞数会变，不存。[authorId] 用来隐藏已屏蔽的作者 */
@Serializable
data class ViewedItem(
    @Serializable(with = ViewedKind.Safe::class) val kind: ViewedKind,
    val id: String,
    val title: String,
    val imageUrl: String = "",
    val authorId: String = "",
    val viewedAtMillis: Long = 0,
) {
    val key: String get() = "${kind.id}:$id"
}

/** 「我的」模块对外提供的浏览记录：各模块的详情页把自己的内容转成 [ViewedItem] 记进来。用 `graph.browsingApi` */
interface BrowsingApi {
    fun record(item: ViewedItem)
}
