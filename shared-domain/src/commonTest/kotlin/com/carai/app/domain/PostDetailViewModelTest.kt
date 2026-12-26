package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.core.time.SystemClock
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.community.PostChanged
import com.carai.app.domain.community.PostDetailViewModel
import com.carai.app.domain.community.PostDraft
import com.carai.app.domain.contract.AuthorBlocked
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PostDetailViewModelTest {
    private var offline = false
    private val engine = MockApi.install(MockHttpEngine(), SystemClock)
    private val graph = AppGraph(
        CoreGraph.forTest(httpEngine = object : HttpEngine {
            override suspend fun execute(request: HttpRequest) =
                if (offline) MockHttpEngine.networkError() else engine.execute(request)
        }),
        AppConfig(useMockApi = false),
    )

    private fun test(block: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher()) {
        graph.login("13800138000", "123456")
        block()
    }
    private fun TestScope.open(id: String = POST) = graph.community.postDetailViewModel(id, backgroundScope)
    private val PostDetailViewModel.post get() = state.value.post!!
    private val PostDetailViewModel.list get() = comments.state.value.items

    @Test
    fun loadsPostAndCommentsAndRecordsHistory() = test {
        val vm = open()
        assertEquals(POST, vm.post.id)
        assertTrue(vm.list.isNotEmpty())
        assertEquals(listOf(POST), graph.user.browsing.items.value.map { it.id })
    }

    @Test
    fun failsThenRetries() = test {
        offline = true
        val vm = open()
        advanceTimeBy(5_000) // 断网时会先重试几次
        assertNotNull(vm.state.value.error)
        assertIs<AppResult.Failure>(vm.like(), "没加载出来时操作要返回失败，不能崩溃")
        offline = false
        vm.load()
        assertNull(vm.state.value.error)
        assertEquals(POST, vm.post.id)
    }

    @Test
    fun likeFavoriteAndChangesFromOtherPages() = test {
        val vm = open()
        val before = vm.post
        vm.like()
        vm.favorite()
        assertEquals(!before.liked, vm.post.liked)
        assertEquals(!before.favorited, vm.post.favorited)
        graph.core.events.post(PostChanged(vm.post.copy(likes = 999)))
        assertEquals(999, vm.post.likes)
        graph.core.events.post(PostChanged(vm.post.copy(id = "other", likes = 1)))
        assertEquals(999, vm.post.likes)
    }

    @Test
    fun commentGoesFirstAndCanBeDeleted() = test {
        val vm = open()
        val count = vm.post.comments
        val target = vm.list.first()
        val c = vm.comment(" 好看 ", target).getOrNull()!!
        assertEquals(c, vm.list.first())
        assertEquals(target.author.id, c.replyTo?.id)
        assertEquals(count + 1, vm.post.comments)
        assertEquals("", vm.draft(target))
        vm.delete(c)
        assertFalse(c in vm.list)
        assertEquals(count, vm.post.comments)
    }

    @Test
    fun unsentCommentIsKeptPerReply() = test {
        val vm = open()
        val target = vm.list.first()
        offline = true
        assertIs<AppResult.Failure>(vm.comment("写了很久", target))
        assertEquals("写了很久", vm.draft(target))
        assertEquals("", vm.draft(null))
    }

    @Test
    fun closesWhenDeletedOrAuthorBlocked() = test {
        val vm = open()
        val commenter = vm.list.first { it.author.id != vm.post.author.id }.author.id
        graph.core.events.post(AuthorBlocked(commenter))
        assertTrue(vm.list.none { it.author.id == commenter })
        assertFalse(vm.state.value.closed)
        graph.core.events.post(AuthorBlocked(vm.post.author.id))
        assertTrue(vm.state.value.closed)

        val mine = graph.community.createPost(PostDraft("我的动态")).getOrNull()!!
        val own = open(mine.id)
        own.delete()
        assertTrue(own.state.value.closed)
    }

    private companion object { const val POST = "recommend-1" }
}
