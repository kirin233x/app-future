package com.carai.app.domain

import com.carai.app.core.badge.BadgeTree

/** 红点的位置，见 docs/modules/guide.md。新位置在这里加一行，并在 [registerBadges] 里登记 */
object AppBadges {
    /** 「我的」头像，由 `me/` 开头的几项汇总 */
    const val ME = "me"
    const val MESSAGES = "me/messages"
    /** 主页底部的助手圆钮 */
    const val ASSISTANT = "assistant"
}

internal fun BadgeTree.registerBadges(graph: AppGraph) {
    count(AppBadges.MESSAGES, graph.messageApi.unread)
    news(AppBadges.ASSISTANT)
}
