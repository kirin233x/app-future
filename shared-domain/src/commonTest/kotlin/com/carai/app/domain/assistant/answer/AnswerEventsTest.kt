package com.carai.app.domain.assistant.answer

import com.carai.app.domain.assistant.answer.AnswerChange.BlockDone
import com.carai.app.domain.assistant.answer.AnswerChange.BlockUpdated
import com.carai.app.domain.assistant.answer.AnswerChange.Failed
import com.carai.app.domain.assistant.answer.AnswerChange.Finished
import com.carai.app.domain.assistant.answer.AnswerChange.TextDelta
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** 流式事件的发出和拼装：乱序、重复、迟到、断流 */
class AnswerEventsTest {
    private fun text(id: String, s: String) = MessageBlock.Text(id, s)
    private val wait = MessageBlock.Pending("open")

    /** 一次正常的回答：查一次数据，两段正文夹一个占位 */
    private fun normal(turn: Int = 1): List<AnswerEvent> = buildList {
        val out = AnswerEvents(turn) { add(it) }
        out.send(AnswerChange.Started)
        out.show(AnswerDraft(listOf(text("content", "我先查")), 0))
        out.progress("正在查询车况")
        out.show(AnswerDraft(listOf(wait), 0))
        out.show(AnswerDraft(listOf(text("a", "电量")), 0))
        out.show(AnswerDraft(listOf(text("a", "电量充足")), 0))
        out.show(AnswerDraft(listOf(text("a", "电量充足。"), wait), 1))
        out.show(AnswerDraft(listOf(text("a", "电量充足。"), text("b", "可以出门")), 2))
        out.send(Finished)
    }

    private val expected = listOf(text("a", "电量充足。"), text("b", "可以出门"))

    @Test
    fun onlyChangesAreSent() {
        val changes = normal().map { it.change }
        assertEquals(1, changes.count { it is TextDelta }, "$changes")
        assertEquals(2, changes.count { it == BlockUpdated(wait) }, "两次占位都要发")
        assertEquals(2, changes.count { it is BlockDone })
        assertEquals(changes.indices.toList(), normal().map { it.seq })
    }

    @Test
    fun shuffledAndRepeatedEventsGiveTheSameAnswer() = repeat(50) { seed ->
        val state = AnswerState(1)
        val events = normal()
        (events + events.shuffled(Random(seed)).take(5)).shuffled(Random(seed + 1000)).forEach(state::accept)
        assertEquals(expected, state.blocks, "种子 $seed")
        assertEquals(Finished, state.end)
    }

    @Test
    fun otherTurnsAndLateEventsAreIgnored() {
        val state = AnswerState(2)
        normal(turn = 1).forEach { assertFalse(state.accept(it)) }
        normal(turn = 2).forEach(state::accept)
        assertFalse(state.accept(AnswerEvent(2, 99, BlockUpdated(text("a", "改掉")))))
        assertFalse(state.accept(normal(turn = 2)[3]))
        assertEquals(expected, state.blocks)
    }

    /** 断流：写完的块和正文里完整的段落留下，半句话和半张卡片不留 */
    @Test
    fun brokenStreamKeepsWhatIsWhole() {
        val state = AnswerState(1)
        val out = AnswerEvents(1) { state.accept(it) }
        out.show(AnswerDraft(listOf(text("a", "第一段"), text("b", "第二段\n\n第三")), 1))
        out.send(Failed("断了"))
        assertEquals(listOf(text("a", "第一段"), text("b", "第二段")), state.blocks)
        assertIs<Failed>(state.end)

        val half = AnswerState(1)
        AnswerEvents(1) { half.accept(it) }.apply { show(AnswerDraft(listOf(text("content", "今天适"), wait), 0)); send(Failed("断了")) }
        assertTrue(half.blocks.isEmpty())
    }

    /** 用户自己停的：看到的文字都留下，占位去掉；之后到的不要 */
    @Test
    fun stoppingKeepsTheTextShown() {
        val state = AnswerState(1)
        val out = AnswerEvents(1) { state.accept(it) }
        out.show(AnswerDraft(listOf(text("a", "第一"), wait), 0))
        out.send(AnswerChange.Cancelled)
        out.show(AnswerDraft(listOf(text("a", "第一段写完了")), 1))
        assertEquals(listOf(text("a", "第一")), state.blocks)
    }
}
