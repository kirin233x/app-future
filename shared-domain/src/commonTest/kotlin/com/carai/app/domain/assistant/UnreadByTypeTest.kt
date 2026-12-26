package com.carai.app.domain.assistant

import com.carai.app.core.CoreGraph
import com.carai.app.domain.AppConfig
import com.carai.app.domain.AppGraph
import com.carai.app.domain.assistant.understand.LocalPlan
import com.carai.app.domain.message.MessageType
import com.carai.app.domain.message.ReceiveMode
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class UnreadByTypeTest {
    /** 问「谁评论了我」就答评论，不能只报未读总数 */
    @Test
    fun answersOnlyTheTypeAskedAbout() = runTest {
        val g = AppGraph(CoreGraph.forTest(), AppConfig(useMockApi = true))
        g.sessionManager.login(Session("t", user = User("u1", "测试", "13800138000")))
        suspend fun ask(text: String): String {
            val call = assertIs<LocalPlan.Run>(g.assistantUnderstanding.understand(text), text).calls.single()
            assertEquals("message_unread", call.name, text)
            return g.assistant[call.name]!!.execute(call).text
        }
        assertTrue(ask("有没有新消息").startsWith("有 6 条未读"), ask("有没有新消息"))
        assertEquals("「评论和 @」有 1 条未读：老王爱露营 评论了你", ask("有没有人评论我"))
        assertTrue("小林的蓝车 赞了你的帖子" in ask("谁赞了我"))
        ask("有几条系统消息").let { assertTrue("没有未读的" in it && "新设备登录提醒" in it, it) }
        ask("有没有新的互动消息").let { assertTrue("3 条未读" in it, it) }

        listOf("打开消息推送" to "push_on", "关闭消息通知" to "push_off").forEach { (said, name) ->
            assertEquals(name, assertIs<LocalPlan.Run>(g.assistantUnderstanding.understand(said), said).calls.single().name)
        }
        // 没屏蔽过时说「打开互动消息」是想看
        val open = assertIs<LocalPlan.Run>(g.assistantUnderstanding.understand("打开互动消息")).calls.single()
        assertEquals(mapOf("category" to "interaction"), assertIs<AssistantReply.Open>(g.assistant[open.name]!!.execute(open)).params)

        g.message.notificationSettings.setMode(listOf(MessageType.COMMENT), ReceiveMode.BLOCK)
        ask("有没有人评论我").let { assertTrue("不接收" in it, it) }
        // 附上的按钮说出来要真能恢复，每一类都要听得懂
        MessageType.entries.filterNot { it.locked }.forEach { type ->
            g.message.notificationSettings.setMode(listOf(type), ReceiveMode.BLOCK)
            val blocked = g.assistant["message_unread"]!!.execute(FunctionCall("message_unread", mapOf("category" to type.keywords.first())))
            val say = assertIs<AssistantReply.Text>(blocked).suggestions.first()
            val call = assertIs<LocalPlan.Run>(g.assistantUnderstanding.understand(say), say).calls.single()
            g.assistant[call.name]!!.execute(call)
            assertEquals(ReceiveMode.NOTIFY, g.message.notificationSettings.prefs.value.modeOf(type), say)
        }

        // 问的不是消息，或者是别的功能
        listOf("有没有新的活动", "有没有优惠", "屏蔽点赞", "有几条充电桩").forEach {
            assertTrue((g.assistantUnderstanding.understand(it) as? LocalPlan.Run)?.calls.orEmpty().none { c -> c.name == "message_unread" }, it)
        }
    }
}
