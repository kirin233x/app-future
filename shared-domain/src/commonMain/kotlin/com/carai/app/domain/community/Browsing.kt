package com.carai.app.domain.community

import com.carai.app.core.i18n.i18n
import com.carai.app.domain.contract.BrowsingApi
import com.carai.app.domain.contract.ViewedItem
import com.carai.app.domain.contract.ViewedKind

/** 记一条看过的帖子；自己的不记 */
fun BrowsingApi.record(post: Post) {
    if (!post.mine) record(ViewedItem(ViewedKind.POST, post.id, post.content.ifBlank { i18n("community_shared_photos") }, post.images.firstOrNull().orEmpty(), post.author.id))
}
