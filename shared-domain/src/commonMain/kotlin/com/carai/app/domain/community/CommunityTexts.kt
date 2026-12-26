package com.carai.app.domain.community

import com.carai.app.core.i18n.text

internal object CommunityTexts {
    val sharedPhotos by text(zh = "分享图片", en = "Shared photos")
    val notMyPost by text(zh = "只能删除自己的帖子", en = "You can only delete your own posts")
    val emptyComment by text(zh = "写点什么再发吧", en = "Write something first")
    val notMyComment by text(zh = "只能删除自己的评论", en = "You can only delete your own comments")
    val emptyPost by text(zh = "写点什么，或者加张图片", en = "Write something or add a photo")
    val postNotLoaded by text(zh = "帖子还没加载出来", en = "The post hasn't loaded yet")
}
