package com.carai.app.domain

import com.carai.app.core.badge.BadgeTree

/** 红点的位置，见 docs/modules/guide.md。新位置在这里加一行，并在 [registerBadges] 里登记 */
object AppBadges {
    /** 「我的」Tab，由下面几项汇总 */
    const val ME = "me"
    const val MESSAGES = "me/messages"
    const val ASSISTANT = "me/assistant"
}

internal fun BadgeTree.registerBadges(graph: AppGraph) {
    count(AppBadges.MESSAGES, graph.messageApi.unread)
    news(AppBadges.ASSISTANT)
}
