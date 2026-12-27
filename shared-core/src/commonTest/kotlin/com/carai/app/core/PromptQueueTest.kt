package com.carai.app.core

import com.carai.app.core.overlay.PromptPriority
import com.carai.app.core.overlay.PromptPriority.BLOCKING
import com.carai.app.core.overlay.PromptPriority.NOTICE
import com.carai.app.core.overlay.PromptPriority.PROMOTION
import com.carai.app.core.overlay.PromptPriority.USER
import com.carai.app.core.overlay.PromptQueue
import com.carai.app.core.overlay.PromptRule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PromptQueueTest {
    private val queue = PromptQueue()
    private val log = mutableListOf<String>()

    private inner class Prompt(val name: String, priority: PromptPriority = USER, key: String? = null, valid: () -> Boolean = { true }) {
        val entry: PromptQueue.Entry = PromptQueue.Entry(PromptRule(priority, key, valid) { log += "+$name" }) { log += "-$name"; done() }
        fun done() = queue.answered(entry)
        fun add() = apply { queue.add(entry) }
    }

    private fun showing(p: Prompt?) = assertTrue(queue.current === p?.entry, "$log")

    /** 营销、可选升级、必须升级一起到：不管谁先到，顺序都一样 */
    @Test
    fun orderDoesNotDependOnArrival() {
        for (order in listOf(listOf(0, 1, 2), listOf(2, 1, 0), listOf(1, 0, 2))) {
            log.clear()
            val busy = Prompt("busy").add()
            val all = listOf(Prompt("ad", PROMOTION), Prompt("new", NOTICE), Prompt("must", BLOCKING))
            order.forEach { all[it].add() }
            listOf(busy, all[2], all[1], all[0]).forEach { showing(it); it.done() }
            showing(null)
            assertEquals(listOf("+busy", "+must", "+new", "+ad"), log)
        }
    }

    @Test
    fun onlyPromotionsStepAside() {
        val confirm = Prompt("confirm").add()
        val must = Prompt("must", BLOCKING).add()
        showing(confirm)
        assertEquals(listOf("+confirm"), log, "正在看的确认框不能被抢走，更不能替用户回答")
        confirm.done(); must.done()

        log.clear()
        Prompt("ad", PROMOTION).add()
        val next = Prompt("ad2", PROMOTION).add()
        val user = Prompt("user").add()
        showing(user)
        assertEquals(listOf("+ad", "-ad", "+user"), log)
        user.done()
        showing(next)
    }

    @Test
    fun hiddenPagesDoNotInterrupt() {
        queue.pageVisible = false
        var active = true
        val ad = Prompt("ad", PROMOTION, valid = { active }).add()
        val notice = Prompt("notice", NOTICE).add()
        showing(null)
        val user = Prompt("user").add()
        showing(user)
        user.done()
        active = false
        queue.pageVisible = true
        showing(notice)
        notice.done()
        showing(null)
        assertEquals(listOf("+user", "+notice", "-ad"), log, "活动等到过期了就不弹")
        ad.done()
    }

    @Test
    fun duplicatesAreDropped() {
        val a = Prompt("a", key = "update").add()
        Prompt("b", key = "update").add()
        showing(a)
        a.done()
        showing(null)
        val c = Prompt("c", key = "update").add()
        showing(c)
    }

    @Test
    fun closingCancelsEverything() {
        Prompt("a").add()
        Prompt("b").add()
        queue.close()
        Prompt("late").add()
        assertEquals(listOf("+a", "-a", "-b", "-late"), log)
        showing(null)
    }

    /** 关掉一个的回调里又弹出一个 */
    @Test
    fun canAddWhileAnswering() {
        val second = Prompt("second", BLOCKING)
        lateinit var ad: PromptQueue.Entry
        ad = PromptQueue.Entry(PromptRule(PROMOTION)) { second.add(); queue.answered(ad) }
        queue.add(ad)
        val user = Prompt("user").add()
        showing(second)
        second.done()
        showing(user)
    }
}
