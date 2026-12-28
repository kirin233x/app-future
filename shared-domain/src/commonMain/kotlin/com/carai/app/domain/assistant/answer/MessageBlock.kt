package com.carai.app.domain.assistant.answer

import com.carai.app.core.markdown.Markdown
import com.carai.app.domain.assistant.AssistantMessage
import com.carai.app.domain.genui.binding.DataContext
import com.carai.app.domain.genui.dsl.UiNode

/** 一条消息里的一块。[id] 在这条消息里不重复，内容更新时不变，界面靠它知道哪块没动 */
sealed interface MessageBlock {
    val id: String

    /** 正文，Markdown。引用的数据已经填好。[unchecked]：里面有模型自己写的数字，在查到的数据里找不到 */
    data class Text(override val id: String, val markdown: String, val unchecked: Boolean = false) : MessageBlock
    /** 动态卡片，已经校验过 */
    data class Card(override val id: String, val node: UiNode, val data: DataContext) : MessageBlock
    /** 还没有生成完的卡片：只占位，不显示半张 */
    data class Pending(override val id: String) : MessageBlock
    /** 这一块显示不了，说明原因；其余的块照常。[retry]：可以让模型只补这一块 */
    data class Broken(override val id: String, val reason: String, val retry: Boolean = true) : MessageBlock
}

internal fun MessageBlock.withId(id: String): MessageBlock = when (this) {
    is MessageBlock.Text -> copy(id = id)
    is MessageBlock.Card -> copy(id = id)
    is MessageBlock.Pending -> copy(id = id)
    is MessageBlock.Broken -> copy(id = id)
}

/** 旧消息按块显示：本地功能返回的一句话、默认卡片继续用原来的写法，界面只认识块。确认卡片由会话单独生成，不是块 */
val AssistantMessage.blocks: List<MessageBlock>
    get() = when (this) {
        is AssistantMessage.Reply -> listOf(MessageBlock.Text("text", Markdown.escape(text)))
        is AssistantMessage.Card -> listOfNotNull(text.takeIf { it.isNotEmpty() }?.let { MessageBlock.Text("text", Markdown.escape(it)) }, MessageBlock.Card("card", node, data))
        is AssistantMessage.Answer -> blocks
        else -> emptyList()
    }
