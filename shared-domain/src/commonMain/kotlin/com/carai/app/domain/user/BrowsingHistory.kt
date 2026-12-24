package com.carai.app.domain.user

import com.carai.app.core.json.SafeEnumSerializer
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.time.AppClock
import com.carai.app.domain.community.Post
import com.carai.app.domain.mall.Product
import com.carai.app.domain.session.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

enum class ViewedKind(val id: String, val title: String) {
    POST("post", "帖子"), PRODUCT("product", "商品");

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

/** 浏览记录：只存在本机，按账号隔离，新的在前、去重、最多 [MAX] 条 */
class BrowsingHistory(private val kv: KeyValueStore, private val clock: AppClock, private val session: SessionManager) {
    private val _items = MutableStateFlow(read())
    val items: StateFlow<List<ViewedItem>> = _items.asStateFlow()

    init { session.addListener { _items.value = read() } }

    /** 自己的帖子不记 */
    fun record(post: Post) {
        if (!post.mine) add(ViewedItem(ViewedKind.POST, post.id, post.content.ifBlank { "分享图片" }.take(MAX_TITLE), post.images.firstOrNull().orEmpty(), post.author.id))
    }

    fun record(product: Product) = add(ViewedItem(ViewedKind.PRODUCT, product.id, product.title, product.imageUrl))

    fun remove(item: ViewedItem) = save(_items.value.filterNot { it.key == item.key })
    fun clear() = save(emptyList())

    private fun add(item: ViewedItem) = save((listOf(item.copy(viewedAtMillis = clock.nowMillis())) + _items.value.filterNot { it.key == item.key }).take(MAX))

    private fun storeKey() = "browsing.${session.current?.user?.id ?: "guest"}"
    private fun read(): List<ViewedItem> = kv.getObject<List<ViewedItem>>(storeKey()).orEmpty()

    private fun save(list: List<ViewedItem>) {
        _items.value = list
        if (list.isEmpty()) kv.remove(storeKey()) else kv.putObject(storeKey(), list)
    }

    companion object {
        const val MAX = 100
        private const val MAX_TITLE = 60
    }
}
