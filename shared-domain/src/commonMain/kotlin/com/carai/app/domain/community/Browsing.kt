package com.carai.app.domain.community

import com.carai.app.core.i18n.tr
import com.carai.app.domain.contract.BrowsingApi
import com.carai.app.domain.contract.ViewedItem
import com.carai.app.domain.contract.ViewedKind

/** 记一条看过的帖子；自己的不记 */
fun BrowsingApi.record(post: Post) {
    if (!post.mine) record(ViewedItem(ViewedKind.POST, post.id, post.content.ifBlank { tr("分享图片", "Shared photos") }, post.images.firstOrNull().orEmpty(), post.author.id))
}
