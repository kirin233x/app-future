package com.carai.app.domain.assistant

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.domain.AppConfig
import com.carai.app.domain.AppGraph
import com.carai.app.domain.assistant.understand.LocalPlan
import com.carai.app.domain.contract.Author
import com.carai.app.domain.contract.AuthorBlocked
import com.carai.app.domain.message.MessageSender
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

class SenderSkillTest {
    /** 按昵称屏蔽某个人：说全名、说一部分、同名太多、找不到、撤销、取消屏蔽 */
    @Test
    fun blocksAPersonByName() = runTest {
        val g = AppGraph(CoreGraph.forTest(), AppConfig())
        g.sessionManager.login(Session("t", user = User("u1", "测试", "13800138000")))
        val understand = g.assistantUnderstanding
        val names = { g.message.notificationSettings.prefs.value.blockedSenders.map { it.name } }
        suspend fun say(text: String): AssistantReply {
            val call = assertIs<LocalPlan.Run>(understand.understand(text), text).calls.single()
            return g.assistant[call.name]!!.execute(call)
        }
        assertTrue("没有屏蔽任何人" in say("我屏蔽了谁").text)
        val done = say("帮我屏蔽一下老王")
        assertEquals(listOf("老王爱露营"), names(), done.text)
        assertTrue("已经屏蔽过" in say("拉黑老王爱露营").text)
        assertTrue("老王爱露营" in say("屏蔽名单").text)
        assertNotNull(assertIs<AssistantReply.Text>(done).undo)()
        assertEquals(emptyList(), names())
        assertTrue("没有找到" in say("屏蔽不存在的人").text)
        assertEquals(emptyList(), names())

        g.message.notificationSettings.block(MessageSender("a", "小林"))
        g.message.notificationSettings.block(MessageSender("b", "小林的蓝车"))
        assertTrue("已取消屏蔽「小林」" in say("取消屏蔽小林").text, "昵称完全一致的优先")
        g.message.notificationSettings.block(MessageSender("c", "小林同学"))
        val which = assertIs<AssistantReply.Text>(say("取消屏蔽小林"))
        assertEquals(setOf("取消屏蔽小林的蓝车", "取消屏蔽小林同学"), which.suggestions.toSet())
        assertEquals(2, names().size, "分不清是谁时不能动")
        assertTrue("屏蔽名单里没有" in say("解除屏蔽阿强").text)

        // 说的是消息类型，或者没说清是谁
        assertEquals("notify_mute", assertIs<LocalPlan.Run>(understand.understand("屏蔽点赞")).calls.single().name)
        assertEquals("notify_unmute", assertIs<LocalPlan.Run>(understand.understand("取消屏蔽活动消息")).calls.single().name)
        listOf("屏蔽他", "屏蔽功能在哪", "怎么屏蔽一个人", "不要屏蔽老王", "屏蔽所有消息").forEach {
            assertTrue((understand.understand(it) as? LocalPlan.Run)?.calls.orEmpty().none { c -> c.name == "sender_block" }, it)
        }
    }

    /** 社区列表靠这个事件立刻去掉 TA 的帖子。以前只有从帖子里屏蔽才发 */
    @Test
    fun blockingAnywhereTellsOpenLists() = runTest {
        val g = AppGraph(CoreGraph.forTest(), AppConfig())
        g.sessionManager.login(Session("t", user = User("u1", "测试", "13800138000")))
        val blocked = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { g.core.events.events<AuthorBlocked>().collect { blocked += it.authorId } }
        g.messageApi.block(Author("a1", "从帖子屏蔽"))
        g.message.notificationSettings.block(MessageSender("a2", "从消息中心屏蔽"))
        g.message.notificationSettings.block(MessageSender("a2", "重复屏蔽"))
        assertEquals(listOf("a1", "a2"), blocked)
        g.assistant["sender_block"]!!.execute(FunctionCall("sender_block", mapOf("name" to "老王爱露营")))
        assertEquals(3, blocked.size)
    }

    /** 昵称里带「充电」：说的和昵称完全一致就是在说这个人，不能去关「用车提醒」 */
    @Test
    fun nicknameThatLooksLikeAMessageType() = runTest {
        val list = """{"code":0,"data":{"items":[{"id":"m1","type":"like","title":"t","content":"c","sender":{"id":"u9","name":"老王爱充电"}}],"nextCursor":null}}"""
        val g = AppGraph(CoreGraph.forTest(MockHttpEngine().on(HttpMethod.GET, "/messages") { MockHttpEngine.json(200, list) }), AppConfig(useMockApi = false))
        g.sessionManager.login(Session("t", user = User("u1", "测试", "13800138000")))
        suspend fun say(text: String): AssistantReply {
            val call = assertIs<LocalPlan.Run>(g.assistantUnderstanding.understand(text), text).calls.single()
            return g.assistant[call.name]!!.execute(call)
        }
        val before = g.message.notificationSettings.prefs.value
        assertTrue("已屏蔽「老王爱充电」" in say("屏蔽老王爱充电").text)
        assertEquals(before.copy(blockedSenders = listOf(MessageSender("u9", "老王爱充电"))), g.message.notificationSettings.prefs.value)
        assertTrue("已取消屏蔽「老王爱充电」" in say("取消屏蔽老王爱充电").text)
        assertEquals(before, g.message.notificationSettings.prefs.value)
        assertTrue("用车提醒" in say("屏蔽充电消息").text)
    }
}
