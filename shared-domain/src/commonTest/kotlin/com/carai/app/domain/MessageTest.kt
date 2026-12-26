package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.json.AppJson
import com.carai.app.core.notify.FakeNotificationService
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.community.FeedChannel
import com.carai.app.domain.community.PostDraft
import com.carai.app.domain.community.PostDraftSession
import com.carai.app.domain.feedback.FeedbackDraft
import com.carai.app.domain.feedback.FeedbackRequest
import com.carai.app.domain.feedback.FeedbackStatus
import com.carai.app.domain.feedback.FeedbackType
import com.carai.app.domain.community.MyPostList
import com.carai.app.domain.message.AppMessage
import com.carai.app.domain.message.Delivery
import com.carai.app.domain.message.DeliveryReason
import com.carai.app.domain.message.MessageCategory
import com.carai.app.domain.message.MessageRepository
import com.carai.app.domain.message.MessageSender
import com.carai.app.domain.message.MessageType
import com.carai.app.domain.message.NotificationPrefs
import com.carai.app.domain.message.QuietDays
import com.carai.app.domain.message.QuietHours
import com.carai.app.domain.message.ReceiveMode
import com.carai.app.domain.router.GuardPages
import com.carai.app.domain.upload.UploadScene
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MessageTest {
    private val push = FakeNotificationService()

    private suspend fun graph() = AppGraph(CoreGraph.forTest(notificationService = push), AppConfig(useMockApi = true)).apply { login("13812345678", MockApi.MOCK_SMS_CODE) }

    private companion object {
        const val MON = 1
        const val FRI = 5
        const val SAT = 6
        const val SUN = 7
    }

    private fun message(type: MessageType, sender: MessageSender? = null) = AppMessage("x", type.id, "标题", "内容", sender)

    @Test
    fun quietHoursCrossMidnight() {
        val q = QuietHours(true, 22 * 60, 7 * 60)
        assertTrue(q.contains(23 * 60, MON) && q.contains(0, MON) && q.contains(6 * 60 + 59, MON))
        assertFalse(q.contains(7 * 60, MON) || q.contains(12 * 60, MON))
        assertFalse(QuietHours(true, 60, 60).contains(60, MON), "起止相同视为没有设置")
    }

    /** 跨夜时按开始那天算 */
    @Test
    fun quietHoursOnSomeDays() {
        val late = 23 * 60
        val early = 6 * 60
        val work = QuietHours(true, 22 * 60, 7 * 60, QuietDays.WORKDAYS)
        assertTrue(work.contains(late, FRI) && work.contains(early, SAT), "周五晚上一直到周六早上")
        assertFalse(work.contains(late, SAT) || work.contains(early, SUN) || work.contains(late, SUN) || work.contains(early, MON), "周日晚上到周一早上不算")
        val weekend = QuietHours(true, 13 * 60, 15 * 60, QuietDays.WEEKEND)
        assertTrue(weekend.contains(14 * 60, SAT) && weekend.contains(14 * 60, SUN))
        assertFalse(weekend.contains(14 * 60, FRI))
        // 老数据没有这一项，服务端以后加了新取值，都按每天算
        listOf("{}", """{"days":"holiday"}""").forEach { assertEquals(QuietDays.EVERY_DAY, AppJson.decodeFromString(QuietHours.serializer(), it).days) }
    }

    @Test
    fun safetyAlertIgnoresEverySwitch() {
        val sender = MessageSender("u", "x")
        val p = NotificationPrefs(enabled = false, quietHours = QuietHours(true, 0, 1439), mutedUntil = Long.MAX_VALUE, blockedSenders = listOf(sender))
            .withMode(MessageType.entries, ReceiveMode.BLOCK)
        assertEquals(Delivery.ALERT, p.decide(message(MessageType.VEHICLE_ALERT), 0, 100, MON))
        assertEquals(ReceiveMode.NOTIFY, p.modeOf(MessageType.VEHICLE_ALERT))
        assertEquals(Delivery.DROP, p.decide(message(MessageType.LIKE), 0, 100, MON))
    }

    @Test
    fun settingsCanBeUndoneUnlessChangedSince() = runTest {
        val s = graph().notificationSettings
        val before = s.prefs.value
        val undo = s.undoable { setMode(listOf(MessageType.LIKE), ReceiveMode.BLOCK) }
        assertEquals(ReceiveMode.BLOCK, s.prefs.value.modeOf(MessageType.LIKE))
        assertTrue(undo())
        assertEquals(before, s.prefs.value)

        val late = s.undoable { block(MessageSender("u1", "a")) }
        s.muteFor(60_000)
        assertEquals(false, late(), "后来又改过，不能盖掉")
        assertTrue(s.prefs.value.isBlocked("u1") && s.prefs.value.mutedUntil > 0)
    }

    /** 几条规则同时成立时，给出的是最先起作用的那条 */
    @Test
    fun explainsWhyAMessageIsNotShown() {
        val like = message(MessageType.LIKE)
        val quiet = NotificationPrefs(quietHours = QuietHours(true, 0, 60))
        assertEquals(DeliveryReason.QUIET_HOURS, quiet.explain(like, 0, 30, MON))
        assertEquals(DeliveryReason.ALLOWED, quiet.explain(like, 0, 90, MON))
        val muted = quiet.copy(mutedUntil = 10)
        assertEquals(DeliveryReason.MUTED, muted.explain(like, 0, 30, MON))
        val silent = muted.withMode(listOf(MessageType.LIKE), ReceiveMode.SILENT)
        assertEquals(DeliveryReason.TYPE_SILENT, silent.explain(like, 0, 30, MON))
        assertEquals(DeliveryReason.PUSH_OFF, silent.copy(enabled = false).explain(like, 0, 30, MON))
        assertEquals(DeliveryReason.TYPE_BLOCKED, muted.withMode(listOf(MessageType.LIKE), ReceiveMode.BLOCK).explain(like, 0, 30, MON))
        assertEquals(DeliveryReason.LOCKED, silent.copy(enabled = false).explain(message(MessageType.VEHICLE_ALERT), 0, 30, MON))
    }

    @Test
    fun eachRuleGivesTheExpectedDelivery() {
        val p = NotificationPrefs()
        val like = message(MessageType.LIKE, MessageSender("u1", "a"))
        assertEquals(Delivery.ALERT, p.decide(like, 0, 600, MON))
        assertEquals(Delivery.QUIET, p.copy(enabled = false).decide(like, 0, 600, MON))
        assertEquals(Delivery.QUIET, p.copy(mutedUntil = 10).decide(like, 9, 600, MON))
        assertEquals(Delivery.ALERT, p.copy(mutedUntil = 10).decide(like, 10, 600, MON))
        assertEquals(Delivery.QUIET, p.withMode(listOf(MessageType.LIKE), ReceiveMode.SILENT).decide(like, 0, 600, MON))
        assertEquals(Delivery.DROP, p.copy(blockedSenders = listOf(MessageSender("u1", "a"))).decide(like, 0, 600, MON))
        assertEquals(Delivery.QUIET, p.decide(message(MessageType.MARKETING), 0, 600, MON), "活动默认不推送")
    }

    @Test
    fun unreadReadAndRealtime() = runTest {
        val g = graph()
        val before = assertNotNull(g.messages.refreshUnread().getOrNull())
        assertTrue(before > 0)
        assertEquals(before, push.badgeCount)

        g.messages.receive(message(MessageType.COMMENT, MessageSender("u9", "b")))
        assertEquals(before + 1, push.badgeCount)
        assertEquals("标题", push.shown.values.last().title)

        g.notificationSettings.update { it.copy(showPreview = false) }
        g.messages.receive(message(MessageType.COMMENT).copy(id = "y"))
        assertFalse(push.shown.getValue("msg-y").body.contains("内容"), "关闭预览后通知里不能出现正文")

        g.messages.markAllRead()
        assertEquals(0, push.badgeCount)
    }

    @Test
    fun blockedSenderDisappearsFromList() = runTest {
        val g = graph()
        val all = g.messages.page(MessageCategory.INTERACTION, null, 50).getOrNull()!!.items
        val sender = all.first { it.sender != null }.sender!!
        g.notificationSettings.block(sender)
        val rest = g.messages.page(MessageCategory.INTERACTION, null, 50).getOrNull()!!.items
        assertTrue(rest.isNotEmpty() && rest.none { it.sender?.id == sender.id })
        g.notificationSettings.unblock(sender.id)
        assertEquals(all.size, g.messages.page(MessageCategory.INTERACTION, null, 50).getOrNull()!!.items.size)
    }

    @Test
    fun unreadCountFollowsSettings() = runTest {
        val g = graph()
        g.onAppStart(GuardPages("login", "agreement", "bind"))
        g.messages.refreshUnread()
        val sender = g.messages.page(MessageCategory.INTERACTION, null, 50).getOrNull()!!.items.first { it.sender != null }.sender!!
        suspend fun expected() = g.messages.page(null, null, 50).getOrNull()!!.items.filter { !it.read && g.notificationSettings.prefs.value.modeOf(it.kind) == ReceiveMode.NOTIFY }.size
        val before = g.messages.unread.value.values.sum()

        g.notificationSettings.block(sender)
        assertTrue(g.core.offline.flush())
        val blocked = g.messages.unread.value.values.sum()
        assertTrue(blocked < before, "屏蔽后他的未读不再算")
        assertEquals(expected(), blocked)
        assertEquals(blocked, push.badgeCount)

        g.notificationSettings.unblock(sender.id)
        assertTrue(g.core.offline.flush())
        assertEquals(before, g.messages.unread.value.values.sum())

        g.notificationSettings.setMode(listOf(MessageType.VEHICLE_REMINDER), ReceiveMode.SILENT)
        assertTrue(g.core.offline.flush())
        assertFalse(MessageType.VEHICLE_REMINDER in g.messages.unread.value)
    }

    @Test
    fun prefsAreKeptPerAccountAndNotOverwrittenBeforeSync() = runTest {
        val g = graph()
        g.notificationSettings.setMode(listOf(MessageType.LIKE), ReceiveMode.BLOCK)
        // 还没提交到服务端，此时拉取不能把改动盖掉
        g.notificationSettings.refresh()
        assertEquals(ReceiveMode.BLOCK, g.notificationSettings.prefs.value.modeOf(MessageType.LIKE))
        g.logout()
        assertEquals(ReceiveMode.NOTIFY, g.notificationSettings.prefs.value.modeOf(MessageType.LIKE))
        g.login("13812345678", MockApi.MOCK_SMS_CODE)
        assertEquals(ReceiveMode.BLOCK, g.notificationSettings.prefs.value.modeOf(MessageType.LIKE))
    }

    @Test
    fun messageRepositoryPagesFiltersAndDeletes() = runTest {
        val repo: MessageRepository = graph().messageRepository
        val first = repo.list(null, null, 10).getOrNull()!!
        assertEquals(10, first.items.size)
        assertTrue(repo.list(null, first.nextKey, 10).getOrNull()!!.items.none { it.id == first.items[0].id })
        assertTrue(repo.list(MessageCategory.VEHICLE, null, 50).getOrNull()!!.items.all { it.kind.category == MessageCategory.VEHICLE })
        repo.delete(first.items[0].id)
        assertTrue(repo.list(null, null, 50).getOrNull()!!.items.none { it.id == first.items[0].id })
    }

    @Test
    fun commentUpdatesCountEverywhere() = runTest {
        val g = graph()
        val post = g.communityRepository.feed(com.carai.app.domain.community.FeedChannel.RECOMMEND, null, 5).getOrNull()!!.items[1]
        assertTrue(g.addComment(post, "  ").getOrNull() == null)
        val c = g.addComment(post, " 好看 ").getOrNull()!!
        assertEquals("好看", c.content)
        assertEquals(c.id, g.communityRepository.comments(post.id, null, 5).getOrNull()!!.items.first().id)
        assertEquals(post.comments + 1, g.communityRepository.post(post.id).getOrNull()!!.comments)
    }

    @Test
    fun topicListsOnlyItsPosts() = runTest {
        val g = graph()
        suspend fun posts() = g.communityRepository.topicPosts("改装", null, 20).getOrNull()!!.items
        assertTrue(posts().isNotEmpty() && posts().all { it.topic == "改装" })
        val mine = g.createPost(PostDraft("换了轮毂", topic = "改装")).getOrNull()!!
        g.createPost(PostDraft("没有话题"))
        assertEquals(mine.id, posts().first().id)
        assertTrue(g.communityRepository.topicPosts("不存在的话题", null, 20).getOrNull()!!.items.isEmpty())
    }

    @Test
    fun replyAndDeleteComment() = runTest {
        val g = graph()
        val post = g.communityRepository.post("recommend-1").getOrNull()!!
        suspend fun comments() = g.communityRepository.comments(post.id, null, 50).getOrNull()!!.items
        val target = comments().first()
        val reply = g.addComment(post, "谢谢", target).getOrNull()!!
        assertEquals(target.author, reply.replyTo)
        // 别人的评论不能删
        assertTrue(g.deleteComment(post, target).getOrNull() == null)
        g.deleteComment(g.communityRepository.post(post.id).getOrNull()!!, reply)
        assertTrue(comments().none { it.id == reply.id })
        assertEquals(post.comments, g.communityRepository.post(post.id).getOrNull()!!.comments)
        // 回复的评论已经不在了
        assertTrue(g.addComment(post, "在吗", reply).getOrNull() == null)
    }

    @Test
    fun favoriteAndDeletePost() = runTest {
        val g = graph()
        val other = g.communityRepository.search("露营", null, 1).getOrNull()!!.items.first()
        assertTrue(g.toggleFavorite(other).getOrNull()!!.favorited)
        assertEquals(listOf(other.id), g.communityRepository.mine(MyPostList.FAVORITES, null, 20).getOrNull()!!.items.map { it.id })
        assertTrue(g.deletePost(other).getOrNull() == null)

        val mine = g.createPost(PostDraft("今天提车了，开心")).getOrNull()!!
        assertEquals(listOf(mine.id), g.communityRepository.mine(MyPostList.PUBLISHED, null, 20).getOrNull()!!.items.map { it.id })
        assertTrue(g.deletePost(mine).getOrNull() != null)
        assertTrue(g.communityRepository.mine(MyPostList.PUBLISHED, null, 20).getOrNull()!!.items.isEmpty())
    }

    @Test
    fun followingFeedFollowsAuthor() = runTest {
        val g = graph()
        suspend fun following() = g.communityRepository.feed(FeedChannel.FOLLOWING, null, 100).getOrNull()!!.items.map { it.author.id }.toSet()
        assertFalse("a3" in following())
        val p = g.toggleFollow(g.authorRepository.profile("a3").getOrNull()!!).getOrNull()!!
        assertTrue(p.followed && "a3" in following())
        suspend fun mine() = g.authorRepository.following(null, 50).getOrNull()!!.items
        assertTrue(mine().any { it.author.id == "a3" } && mine().all { it.followed })
        g.toggleFollow(p)
        assertFalse(mine().any { it.author.id == "a3" })
    }

    @Test
    fun blockedAuthorDisappearsEverywhere() = runTest {
        val g = graph()
        suspend fun feed() = g.communityRepository.feed(FeedChannel.RECOMMEND, null, 50).getOrNull()!!.items
        val author = feed().first().author
        val commenter = g.communityRepository.comments("recommend-1", null, 50).getOrNull()!!.items.first().author
        g.messageApi.block(author)
        g.messageApi.block(commenter)
        assertTrue(feed().isNotEmpty() && feed().none { it.author.id == author.id })
        assertTrue(g.communityRepository.search(author.name, null, 50).getOrNull()!!.items.isEmpty())
        assertTrue(g.communityRepository.comments("recommend-1", null, 50).getOrNull()!!.items.none { it.author.id == commenter.id })
        g.notificationSettings.unblock(author.id)
        assertTrue(feed().any { it.author.id == author.id })
    }

    @Test
    fun searchPostsAndProducts() = runTest {
        val g = graph()
        val posts = g.communityRepository.search("露营", null, 5).getOrNull()!!
        assertTrue(posts.items.isNotEmpty() && posts.items.all { "露营" in it.content })
        assertTrue(g.mallRepository.search("充电", null, 5).getOrNull()!!.items.isNotEmpty())
        assertTrue(g.mallRepository.search("不存在的东西", null, 5).getOrNull()!!.items.isEmpty())
    }

    @Test
    fun spokenCategoriesMapToTypes() {
        assertEquals(listOf(MessageType.MARKETING), MessageType.match("营销推送"))
        assertEquals(MessageCategory.INTERACTION.types, MessageType.match("互动消息"))
        assertEquals(listOf(MessageType.LIKE), MessageType.match("点赞通知"))
        assertEquals(emptyList(), MessageType.match("天气"))
    }

    @Test
    fun feedbackIsValidatedAndListed() = runTest {
        val g = graph()
        assertNotNull(g.submitFeedback(FeedbackRequest(FeedbackType.APP, "  坏了 ")).errorOrNull())
        val sent = assertNotNull(g.submitFeedback(FeedbackRequest(FeedbackType.APP, " 页面加载太慢了 ")).getOrNull())
        assertEquals("页面加载太慢了", sent.content)
        val first = g.feedbackRepository.history(null, 10).getOrNull()!!.items.first()
        assertEquals(sent.id to FeedbackStatus.SUBMITTED, first.id to first.status)
        assertEquals(FeedbackType.SUGGESTION, FeedbackType.guess("建议增加车辆共享"))
        assertEquals(FeedbackType.VEHICLE, FeedbackType.guess("空调不制冷"))
    }

    @Test
    fun givenFeedbackDoesNotOverwriteTheDraft() {
        val old = FeedbackDraft(FeedbackType.VEHICLE, "空调不制冷", "13800000000")
        assertEquals(old.copy(content = "空调不制冷\n\n希望能定时"), old.plus("希望能定时"))
        assertEquals(old, old.plus("空调不制冷"), "同一句话不重复加")
        assertEquals(FeedbackDraft(FeedbackType.SUGGESTION, "希望能定时"), FeedbackDraft().plus("希望能定时"))
    }

    /** 从助手说「发条动态说……」进来写的是另一篇，之前写了一半的不能丢 */
    @Test
    fun writingAnotherPostKeepsTheOldDraft() {
        val store = CoreGraph.forTest().drafts
        val old = PostDraft("写了一半")
        PostDraftSession(store, "").save(old)

        val other = PostDraftSession(store, "今天天气真好")
        assertEquals(null, other.saved)
        assertTrue(other.savingReplaces)
        other.drop()
        val again = PostDraftSession(store, "")
        assertEquals(old, again.saved)
        assertEquals(false, again.savingReplaces)

        other.save(PostDraft("今天天气真好"))
        assertEquals("今天天气真好", PostDraftSession(store, "").saved?.content)
        again.drop()
        assertEquals(null, PostDraftSession(store, "").saved)
        assertEquals(false, PostDraftSession(store, "新的").savingReplaces)
    }

    @Test
    fun publishedPostAppearsFirst() = runTest {
        val g = graph()
        assertNotNull(g.createPost(PostDraft("  ")).errorOrNull())
        val url = assertNotNull(g.uploadRepository.image("/tmp/a.jpg", UploadScene.POST).getOrNull())
        val post = assertNotNull(g.createPost(PostDraft("今天去露营了", listOf(url), "自驾游")).getOrNull())
        assertEquals(post.id, g.communityRepository.feed(FeedChannel.RECOMMEND, null, 5).getOrNull()!!.items.first().id)
    }
}
