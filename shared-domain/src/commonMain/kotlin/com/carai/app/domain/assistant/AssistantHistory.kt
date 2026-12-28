package com.carai.app.domain.assistant

import com.carai.app.core.crypto.Digest
import com.carai.app.core.mask.Masker
import com.carai.app.core.storage.AccountStores
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.time.AppClock
import com.carai.app.domain.assistant.answer.CardSnapshot
import com.carai.app.domain.assistant.answer.MessageBlock
import com.carai.app.domain.assistant.answer.blocks
import com.carai.app.domain.genui.registry.ComponentRegistry
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * 上次的对话，只用来看：正文、去掉按钮的卡片，和卡片上用到的那几个数。
 * 不存模型的上下文、确认凭证和能执行的动作，所以打开旧对话不会重新查询，也不会做任何事。
 *
 * 存在账号自己的空间里，并记下当时是哪辆车、哪些权限，对不上就不显示；换号、换车、收回授权时由 [follow] 删掉。
 */
class AssistantHistory(private val accounts: AccountStores, private val clock: AppClock, private val components: () -> ComponentRegistry, private val owners: AssistantOwners) {
    @Serializable
    private data class Block(val text: String? = null, val unchecked: Boolean = false, val node: JsonObject? = null, val data: JsonObject? = null)

    @Serializable
    private data class Message(val at: Long, val user: Boolean = false, val local: Boolean = false, val blocks: List<Block>)

    @Serializable
    private data class Saved(val version: Int = 0, val owner: String = "", val messages: List<Message> = emptyList())

    private var past: List<Message> = emptyList()
    private val times = HashMap<Int, Long>()

    /** 上次的对话，每个回答带着当时的时间。[id] 给每条消息编号 */
    fun load(id: () -> Int): List<AssistantMessage> {
        val owner = owners.now()
        val saved = runCatching { accounts.of(owner.userId).getObject<Saved>(KEY) }.getOrNull()
        past = saved?.takeIf { it.version == VERSION && it.owner == tag(owner) }?.messages.orEmpty().filter { clock.nowMillis() - it.at in 0..KEEP_MS }
        return past.map { m ->
            if (m.user) AssistantMessage.User(id(), m.blocks.firstOrNull()?.text.orEmpty())
            else AssistantMessage.Answer(id(), m.blocks.mapIndexedNotNull { i, b -> b.restore("p$i") }, done = true, source = if (m.local) AnswerSource.LOCAL else AnswerSource.CLOUD, pastAt = m.at)
        }
    }

    /** 记下这次会话的消息，接在 [load] 出来的后面 */
    fun save(live: List<AssistantMessage>, owner: AssistantOwner) {
        val now = clock.nowMillis()
        // 开头的问候不用存
        val said = live.dropWhile { it !is AssistantMessage.User }
        if (said.isEmpty()) return
        val mine = said.mapNotNull { m -> message(m, times.getOrPut(m.id) { now }) }
        accounts.of(owner.userId).putObject(KEY, Saved(VERSION, tag(owner), (past + mine).takeLast(MAX_MESSAGES)))
    }

    fun clear(owner: AssistantOwner) {
        past = emptyList()
        times.clear()
        accounts.of(owner.userId).remove(KEY)
    }

    /** 助手没有打开时也要跟着删，由启动任务一直运行 */
    suspend fun follow() {
        var owner = owners.now()
        owners.changes.collect {
            val now = owners.now()
            if (owner.leftFor(now)) clear(owner)
            owner = now
        }
    }

    private fun message(m: AssistantMessage, at: Long): Message? = when (m) {
        is AssistantMessage.User -> Message(at, user = true, blocks = listOf(Block(Masker.maskText(m.text))))
        is AssistantMessage.Confirm -> Message(at, local = true, blocks = listOf(Block("${m.title}：${m.result.ifEmpty { "没有执行" }}")))
        is AssistantMessage.Reply, is AssistantMessage.Card, is AssistantMessage.Answer ->
            m.blocks.mapNotNull(::snapshot).takeIf { it.isNotEmpty() }?.let { Message(at, local = (m as? AssistantMessage.Answer)?.source != AnswerSource.CLOUD && (m as? AssistantMessage.Card)?.source != AnswerSource.CLOUD, blocks = it) }
        is AssistantMessage.Thinking -> null
    }

    private fun snapshot(b: MessageBlock): Block? = when (b) {
        is MessageBlock.Text -> Block(Masker.maskText(b.markdown), b.unchecked)
        is MessageBlock.Card -> CardSnapshot.take(b.node, b.data).let { (node, data) -> Block(node = node, data = data) }
        is MessageBlock.Pending, is MessageBlock.Broken -> null
    }

    private fun Block.restore(id: String): MessageBlock? =
        if (text != null) MessageBlock.Text(id, text, unchecked) else node?.let { CardSnapshot.restore(it, data, components()) }?.let { (node, data) -> MessageBlock.Card(id, node, data) }

    private fun tag(o: AssistantOwner) = Digest.sha256Hex("${o.userId}|${o.vin}|${o.access}")

    private companion object {
        const val KEY = "assistant.history"
        const val VERSION = 1
        const val MAX_MESSAGES = 40
        const val KEEP_MS = 7 * 24 * 3600_000L
    }
}
