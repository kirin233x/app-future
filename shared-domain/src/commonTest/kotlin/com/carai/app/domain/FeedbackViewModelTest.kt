package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.log.LogLevel
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.time.SystemClock
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.feedback.FeedbackDraft
import com.carai.app.domain.feedback.FeedbackType
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FeedbackViewModelTest {
    private var offline = false
    private var sent = ""
    private var uploadedFiles = 0
    private var rejectUploads = false
    private val engine = MockApi.install(MockHttpEngine(), SystemClock)
    private val graph = AppGraph(
        CoreGraph.forTest(httpEngine = object : HttpEngine {
            override suspend fun execute(request: HttpRequest) = if (offline) MockHttpEngine.networkError() else {
                request.multipart?.let { uploadedFiles = it.count { p -> p.filePath != null } }
                if (rejectUploads && request.multipart != null) MockHttpEngine.networkError()
                if (request.url.endsWith("/feedback")) sent = request.body!!.decodeToString()
                engine.execute(request)
            }
        }),
        AppConfig(useMockApi = false),
    )

    private fun test(block: suspend TestScope.() -> Unit) = runTest {
        graph.login("13812345678", MockApi.MOCK_SMS_CODE)
        block()
    }
    private fun TestScope.open(given: String = "") = graph.user.feedbackViewModel(given, backgroundScope)

    @Test
    fun savesDraftAfterPauseAndRestoresIt() = test {
        val vm = open()
        vm.edit(FeedbackDraft(content = "空调"))
        advanceTimeBy(500)
        vm.edit(FeedbackDraft(content = "空调不制冷", contact = "wx"))
        advanceTimeBy(500)
        assertEquals("", open().draft.content, "还在输入时不保存")
        advanceTimeBy(400)
        runCurrent()
        assertEquals(FeedbackDraft(content = "空调不制冷", contact = "wx"), open().draft)
        assertEquals("空调不制冷\n\n希望能定时", open("希望能定时").draft.content, "带来的内容接在草稿后面")
        vm.edit(FeedbackDraft(content = " "))
        vm.saveDraft()
        assertEquals(FeedbackDraft(), open().draft, "清空内容等于删掉草稿")
    }

    @Test
    fun submitGuessesTypeAndDropsTheDraft() = test {
        val vm = open()
        vm.edit(FeedbackDraft(content = "空调不制冷了"))
        val f = vm.submit(emptyList(), withDevice = false, withLogs = false).getOrNull()!!
        assertEquals(FeedbackType.VEHICLE, f.type)
        assertTrue("空调不制冷了" in sent)
        assertFalse("platform" in sent, "用户没同意就不能带设备信息")
        // 停止输入后的自动保存、离开页面时的保存，都不能把已提交的内容又存回去
        advanceTimeBy(2_000)
        vm.saveDraft()
        assertEquals(FeedbackDraft(), open().draft)
    }

    @Test
    fun failedSubmitKeepsTheDraft() = test {
        val vm = open()
        vm.edit(FeedbackDraft(FeedbackType.APP, "页面加载太慢了"))
        offline = true
        assertNotNull(vm.submit(emptyList(), withDevice = true, withLogs = false).errorOrNull())
        assertFalse(vm.submitting.value)
        vm.saveDraft()
        assertEquals("页面加载太慢了", open().draft.content)
        offline = false
        assertNotNull(vm.submit(emptyList(), withDevice = true, withLogs = false).getOrNull())
        assertTrue("platform" in sent && "\"env\"" in sent)
    }

    @Test
    fun logsGoAlongOnlyWithConsentAndNeverBlockTheFeedback() = test {
        graph.core.fileLog.log(LogLevel.INFO, "Test", "打开了充电地图", null)
        suspend fun submit(withLogs: Boolean) = open().run {
            edit(FeedbackDraft(content = "充电地图打不开"))
            submit(emptyList(), withDevice = false, withLogs = withLogs).getOrNull()
        }
        submit(withLogs = false)
        assertEquals(0, uploadedFiles)
        submit(withLogs = true)
        assertEquals(1, uploadedFiles)
        assertTrue("\"logUrl\":\"http" in sent)
        rejectUploads = true
        assertNotNull(submit(withLogs = true), "日志传不上去，反馈照样能提交")
        assertTrue("\"logUrl\":\"http" !in sent)
    }
}
