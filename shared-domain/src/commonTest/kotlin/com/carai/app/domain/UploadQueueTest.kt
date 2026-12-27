package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.IDEMPOTENCY_KEY_HEADER
import com.carai.app.core.platform.FakeSystemService
import com.carai.app.core.platform.NetworkType
import com.carai.app.core.platform.SystemState
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.storage.InMemoryFileSystem
import com.carai.app.core.storage.InMemoryKeyValueStore
import com.carai.app.core.storage.KeptFiles
import com.carai.app.core.time.FixedClock
import com.carai.app.domain.community.PostDraft
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.domain.support.FaultyBackend
import com.carai.app.domain.upload.UploadQueue
import com.carai.app.domain.upload.UploadRepository
import com.carai.app.domain.upload.UploadScene
import com.carai.app.domain.upload.UploadState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class UploadQueueTest {
    private val kv = InMemoryKeyValueStore()
    private val files = InMemoryFileSystem()
    private val kept = KeptFiles(files)
    private val system = FakeSystemService()
    private val network = CoreGraph.forTest(systemService = system).apply { observeSystem() }.network
    private val clock = FixedClock(Instant.fromEpochMilliseconds(1_700_000_000_000))
    private var user: String? = "u1"

    /** 每次上传的（路径, 幂等键）；[answer] 决定结果 */
    private val sent = mutableListOf<Pair<String, String>>()
    private var active = 0
    private var mostActive = 0
    private var answer: suspend (path: String) -> AppResult<String> = { AppResult.Success("https://cdn/$it") }

    private val repo = object : UploadRepository {
        override suspend fun image(path: String, scene: UploadScene, onProgress: (Float) -> Unit, key: String): AppResult<String> {
            sent += path to key
            active++
            mostActive = maxOf(mostActive, active)
            try {
                onProgress(0.5f)
                return answer(path)
            } finally {
                active--
            }
        }
        override suspend fun logs(paths: List<String>) = AppResult.Success("")
    }

    /** 同一份本地数据重新打开 App */
    private fun launchApp() = UploadQueue(repo, kv, kept, network, clock) { user }

    private fun UploadQueue.pick(group: String = GROUP): String {
        val path = "${files.cacheDir}/picked/${files.list(files.cacheDir + "/picked").size}.jpg"
        files.writeText(path, "photo")
        return assertNotNull(keep(group, path))
    }

    private fun test(body: suspend TestScope.(process: () -> CoroutineScope) -> Unit) = runTest {
        val jobs = mutableListOf<Job>()
        body { CoroutineScope(coroutineContext + Job().also { jobs += it }) }
        jobs.forEach { it.cancelAndJoin() }
    }

    @Test
    fun leavingThePageDoesNotStopTheUpload() = test { process ->
        val gate = CompletableDeferred<Unit>()
        answer = { gate.await(); AppResult.Success("url") }
        val queue = launchApp().also { it.start(process()) }
        val file = queue.pick()
        var progress = 0f
        val page = launch { queue.upload(GROUP, file, UploadScene.POST) { progress = it } }
        runCurrent()
        assertEquals(0.5f, progress)
        page.cancelAndJoin()
        gate.complete(Unit); runCurrent()
        assertEquals("url", queue.upload(GROUP, file, UploadScene.POST).getOrNull(), "回来接着等，不重传")
        assertEquals(1, sent.size)
        queue.finish(GROUP)
        assertTrue(queue.tasks.value.isEmpty())
        assertFalse(kept.exists(GROUP, file))
    }

    @Test
    fun continuesAfterRestartWithTheSameKey() = test { process ->
        answer = { awaitCancellation() }
        val first = process()
        val queue = launchApp().also { it.start(first) }
        val file = queue.pick()
        launch { queue.upload(GROUP, file, UploadScene.POST) }.also { runCurrent(); it.cancelAndJoin() }
        first.coroutineContext[Job]!!.cancelAndJoin()

        answer = { AppResult.Success("url") }
        val again = launchApp().also { it.start(process()) }
        runCurrent()
        assertEquals(UploadState.DONE, again.tasks.value.single().state)
        assertEquals(1, sent.map { it.second }.distinct().size, "服务端可能已经收到过第一次的")
    }

    @Test
    fun waitsForTheNetworkWithoutGivingUp() = test { process ->
        network.simulateOffline(true)
        val queue = launchApp().also { it.start(process()) }
        val result = async { queue.upload(GROUP, queue.pick(), UploadScene.POST) }
        advanceUntilIdle()
        assertTrue(sent.isEmpty())
        // 传到一半断网
        answer = { network.simulateOffline(true); AppResult.Failure(AppError.Network("lost")) }
        repeat(6) { network.simulateOffline(false); advanceUntilIdle() }
        assertEquals(6, sent.size)
        assertFalse(result.isCompleted, "断网不算失败")
        answer = { AppResult.Success("url") }
        network.simulateOffline(false); advanceUntilIdle()
        assertEquals("url", result.await().getOrNull())
    }

    @Test
    fun retriesThenFailsAndCanBeRetriedByTheUser() = test { process ->
        answer = { AppResult.Failure(AppError.Http(503, "")) }
        val queue = launchApp().also { it.start(process()) }
        val file = queue.pick()
        assertIs<AppError.Platform>(queue.upload(GROUP, file, UploadScene.POST).errorOrNull())
        assertEquals(4, sent.size)
        answer = { AppResult.Failure(AppError.Http(413, "")) }
        assertNotNull(queue.upload(GROUP, file, UploadScene.POST).errorOrNull())
        assertEquals(5, sent.size, "服务端明确拒绝的不重试")
        answer = { AppResult.Success("url") }
        assertEquals("url", queue.upload(GROUP, file, UploadScene.POST).getOrNull())
        assertEquals(1, sent.map { it.second }.distinct().size)
        val gone = queue.pick()
        files.delete(kept.path(GROUP, gone))
        assertNotNull(queue.upload(GROUP, gone, UploadScene.POST).errorOrNull())
        assertEquals(6, sent.size, "文件没了就不发请求")
    }

    @Test
    fun removedUploadsNeverComeBack() = test { process ->
        val gate = CompletableDeferred<Unit>()
        answer = { gate.await(); AppResult.Success("url") }
        val queue = launchApp().also { it.start(process()) }
        val file = queue.pick()
        val waiting = async { queue.upload(GROUP, file, UploadScene.POST) }
        runCurrent()
        queue.remove(GROUP, file)
        gate.complete(Unit); advanceUntilIdle()
        assertIs<AppError.Cancelled>(waiting.await().errorOrNull())
        assertTrue(queue.tasks.value.isEmpty() && launchApp().tasks.value.isEmpty())
        assertFalse(kept.exists(GROUP, file))
    }

    @Test
    fun pausedStaysPausedAfterRestart() = test { process ->
        answer = { awaitCancellation() }
        val queue = launchApp().also { it.start(process()) }
        val file = queue.pick()
        val waiting = async { queue.upload(GROUP, file, UploadScene.POST) }
        runCurrent()
        queue.pause(GROUP, file); runCurrent()
        assertEquals(0, active, "正在传的要停下")
        assertNotNull(waiting.await().errorOrNull())

        answer = { AppResult.Success("url") }
        val again = launchApp().also { it.start(process()) }
        advanceUntilIdle()
        assertEquals(1, sent.size)
        assertEquals("url", again.upload(GROUP, file, UploadScene.POST).getOrNull())
    }

    @Test
    fun onlyTheOwnerUploads() = test { process ->
        network.simulateOffline(true)
        val queue = launchApp().also { it.start(process()) }
        val waiting = launch { queue.upload(GROUP, queue.pick(), UploadScene.POST) }
        runCurrent()
        user = "u2"
        network.simulateOffline(false); advanceUntilIdle()
        assertTrue(sent.isEmpty(), "不能用别人的身份传")
        user = "u1"
        queue.wake(); advanceUntilIdle()
        assertEquals(1, sent.size)
        waiting.join()
    }

    /** 传到一半换了账号：旧账号的请求停掉，不会失败，也不会记到新账号名下 */
    @Test
    fun switchingAccountStopsTheRunningOne() = test { process ->
        answer = { awaitCancellation() }
        val queue = launchApp().also { it.start(process()) }
        val waiting = launch { queue.upload(GROUP, queue.pick(), UploadScene.POST) }
        runCurrent()
        user = "u2"; queue.wake(); runCurrent()
        assertEquals(0, active)
        assertEquals(UploadState.WAITING, queue.tasks.value.single().state)
        waiting.cancel()
    }

    @Test
    fun fewerAtOnceOnCellular() = test { process ->
        val gate = CompletableDeferred<Unit>()
        answer = { gate.await(); AppResult.Success("url") }
        val queue = launchApp().also { it.start(process()) }
        system.emit(SystemState(network = NetworkType.CELLULAR))
        val all = List(5) { launch { queue.upload(GROUP, queue.pick(), UploadScene.POST) } }
        runCurrent()
        assertEquals(1, mostActive)
        system.emit(SystemState(network = NetworkType.WIFI)); runCurrent()
        assertEquals(3, mostActive)
        gate.complete(Unit); advanceUntilIdle()
        assertTrue(all.all { it.isCompleted })
        assertEquals(5, sent.size)
    }

    @Test
    fun orphansAreCleanedOnTheNextLaunch() = test { process ->
        network.simulateOffline(true)
        val queue = launchApp().also { it.start(process()) }
        listOf("post.kept", "post.lost").forEach { g -> launch { queue.upload(g, queue.pick(g), UploadScene.POST) }.also { runCurrent(); it.cancel() } }
        val unclaimed = queue.pick("post.unclaimed")

        val again = launchApp()
        launch { again.upload("post.new", again.pick("post.new"), UploadScene.POST) }.also { runCurrent(); it.cancel() }
        again.dropOrphans("post.", keep = "post.kept")
        again.start(process()); runCurrent()
        assertEquals(listOf("post.kept", "post.new"), again.tasks.value.map { it.group })
        assertFalse(kept.exists("post.unclaimed", unclaimed))
        assertTrue(again.tasks.value.all { kept.exists(it.group, it.file) })

        clock.advanceMillis(31L * 24 * 3600_000)
        val later = launchApp().also { it.start(process()) }
        runCurrent()
        assertTrue(later.tasks.value.isEmpty() && files.list("${files.filesDir}/kept").isEmpty(), "草稿过期后文件也不留")
    }

    @Test
    fun theKeyIsSentToTheServer() = runTest {
        val backend = FaultyBackend()
        val keys = mutableListOf<String?>()
        backend.onRequest = { if (it.isUpload || "/posts" in it.url) keys += it.headers[IDEMPOTENCY_KEY_HEADER] }
        val graph = AppGraph(CoreGraph.forTest(httpEngine = backend), AppConfig(useMockApi = false))
        graph.sessionManager.login(Session("mock-token-u1", user = User("u1", "u1")))
        graph.uploadRepository.image("/a.jpg", UploadScene.POST, key = "k1")
        val draft = PostDraft("你好", id = "d1")
        graph.community.createPost(draft); graph.community.createPost(draft); graph.community.createPost(draft.copy(content = "改过"))
        assertEquals("k1", keys[0])
        assertEquals(keys[1], keys[2], "重复提交同一篇")
        assertTrue(keys[3] != keys[1])
    }

    private companion object { const val GROUP = "post.1" }
}
