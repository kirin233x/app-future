package com.carai.app.domain.assistant.answer

/** 一条回答生成过程中的一件事。[turn] 是第几次提问，[seq] 在这次提问里从 0 递增 */
data class AnswerEvent(val turn: Int, val seq: Int, val change: AnswerChange)

sealed interface AnswerChange {
    data object Started : AnswerChange
    /** 去查数据了，[doing] 给用户看。同时交来的回答没有用上这些数据，前面显示的不算 */
    data class Progress(val doing: String) : AnswerChange
    data class TextDelta(val id: String, val more: String) : AnswerChange
    /** 这一块写完了，断流也留着 */
    data class BlockDone(val block: MessageBlock) : AnswerChange
    /** 还没写完的块换成新的样子，包括卡片的占位 */
    data class BlockUpdated(val block: MessageBlock) : AnswerChange
    data object Finished : AnswerChange
    /** 用户停止，或离开了页面 */
    data object Cancelled : AnswerChange
    data class Failed(val reason: String) : AnswerChange
}

/** 到目前为止的回答。前 [done] 块已经写完 */
class AnswerDraft(val blocks: List<MessageBlock>, val done: Int)

/** 把一次次「到目前为止的全文」变成事件，只发变化的部分 */
class AnswerEvents(private val turn: Int, private val emit: (AnswerEvent) -> Unit) {
    private var seq = 0
    private val sent = HashMap<String, MessageBlock>()
    private val closed = HashSet<String>()

    fun send(change: AnswerChange) = emit(AnswerEvent(turn, seq++, change))

    fun progress(doing: String) {
        sent.clear()
        closed.clear()
        send(AnswerChange.Progress(doing))
    }

    fun show(draft: AnswerDraft) {
        // 占位换成了真正的块，下一个占位要重新发
        sent.keys.retainAll(draft.blocks.mapTo(HashSet()) { it.id })
        draft.blocks.forEachIndexed { i, b -> if (b.id !in closed) send(b, i < draft.done) }
    }

    private fun send(b: MessageBlock, done: Boolean) {
        val before = sent.put(b.id, b)
        when {
            done -> { closed += b.id; send(AnswerChange.BlockDone(b)) }
            b is MessageBlock.Text && before is MessageBlock.Text && b.markdown.startsWith(before.markdown) ->
                if (b.markdown.length > before.markdown.length) send(AnswerChange.TextDelta(b.id, b.markdown.substring(before.markdown.length)))
            b != before -> send(AnswerChange.BlockUpdated(b))
        }
    }
}

/** 按事件拼出回答。别的提问的、重复的、结束以后才到的一律不要；早到的等前面的到了再用 */
class AnswerState(private val turn: Int) {
    private var next = 0
    private val early = HashMap<Int, AnswerChange>()
    private val closed = HashSet<String>()

    var blocks: List<MessageBlock> = emptyList()
        private set
    var doing = ""
        private set
    /** 结束的原因，还在生成时为 null */
    var end: AnswerChange? = null
        private set

    /** 返回有没有变化 */
    fun accept(e: AnswerEvent): Boolean {
        if (e.turn != turn || e.seq < next || e.seq - next > MAX_EARLY || end != null) return false
        early[e.seq] = e.change
        val from = next
        while (end == null) apply(early.remove(next) ?: break).also { next++ }
        return next > from
    }

    private fun apply(c: AnswerChange) {
        when (c) {
            AnswerChange.Started -> Unit
            is AnswerChange.Progress -> { blocks = emptyList(); closed.clear(); doing = c.doing }
            is AnswerChange.TextDelta -> blocks = blocks.map { if (it.id == c.id && it is MessageBlock.Text) it.copy(markdown = it.markdown + c.more) else it }
            is AnswerChange.BlockDone -> { closed += c.block.id; put(c.block) }
            is AnswerChange.BlockUpdated -> if (c.block.id !in closed) put(c.block)
            AnswerChange.Finished, AnswerChange.Cancelled -> { end = c; blocks = blocks.filter { it !is MessageBlock.Pending } }
            is AnswerChange.Failed -> { end = c; blocks = blocks.mapNotNull(::whole) }
        }
    }

    private fun put(b: MessageBlock) {
        blocks = if (blocks.any { it.id == b.id }) blocks.map { if (it.id == b.id) b else it } else blocks.filter { it !is MessageBlock.Pending } + b
    }

    /** 断流时能留下的：写完的块，和没写完的正文里已经完整的段落 */
    private fun whole(b: MessageBlock): MessageBlock? = when {
        b.id in closed -> b
        b is MessageBlock.Text -> b.markdown.substringBeforeLast("\n\n", "").takeIf { it.isNotBlank() }?.let { b.copy(markdown = it) }
        else -> null
    }

    private companion object { const val MAX_EARLY = 200 }
}
