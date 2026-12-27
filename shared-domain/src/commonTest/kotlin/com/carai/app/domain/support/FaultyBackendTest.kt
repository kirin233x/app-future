package com.carai.app.domain.support

import com.carai.app.core.CoreGraph
import com.carai.app.core.bridge.FakeNativeChannel
import com.carai.app.core.bridge.await
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.result.AppError
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.AppConfig
import com.carai.app.domain.AppGraph
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.ControlRequest
import com.carai.app.domain.vehicle.RemoteVehicleRepository
import com.carai.app.domain.vehicle.VehicleRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 证明测试设施本身可靠：能稳定造出乱序、超时、错误、没有响应和取消 */
@OptIn(ExperimentalCoroutinesApi::class)
class FaultyBackendTest {
    private val vin = "LCARA100000000001"

    private fun run(block: suspend TestScope.(FaultyBackend, VehicleRepository) -> Unit) = runTest {
        val backend = FaultyBackend()
        val graph = AppGraph(CoreGraph.forTest(httpEngine = backend), AppConfig(useMockApi = false))
        graph.sessionManager.login(Session("mock-token-u1", user = User("u1", "u1")))
        block(backend, RemoteVehicleRepository(graph.apiClient))
    }

    /** 旧请求晚返回：先发的后到，拿到的是旧数据。连跑多次结果一样 */
    @Test
    fun anOldResponseCanArriveAfterANewerOne() = repeat(20) {
        run { backend, _ ->
            // 业务客户端会把同时发出的相同 GET 合并成一个，这里要两个独立的请求
            val http = CoreGraph.forTest(httpEngine = backend).httpClient(HttpConfig("https://api.example.com/v1", defaultHeaders = mapOf("Authorization" to "Bearer mock-token-u1")))
            val repo = RemoteVehicleRepository(http)
            val late = backend.holdResponse("/status", times = 1)
            val order = mutableListOf<String>()
            val old = async { repo.status(vin).getOrNull()!!.locked.also { order += "old" } }
            runCurrent()
            val locked = repo.status(vin).getOrNull()!!.locked
            val ticket = repo.sendCommand(vin, "c1", ControlRequest(if (locked) ControlCommand.UNLOCK else ControlCommand.LOCK)).getOrNull()!!
            repeat(5) { repo.commandResult(vin, ticket.id) }
            val fresh = repo.status(vin).getOrNull()!!.locked.also { order += "new" }
            late.release()
            assertEquals(locked, old.await(), "晚到的是旧数据")
            assertEquals(!locked, fresh)
            assertEquals(listOf("new", "old"), order)
        }
    }

    @Test
    fun faultsAreExactAndStop() = run { backend, repo ->
        backend.fail("/status", times = 3)
        assertIs<AppError.Network>(repo.status(vin).errorOrNull())
        assertEquals(3, backend.requests.count { it == "GET /vehicles/$vin/status" }, "首次加两次重试：${backend.requests}")
        assertTrue(repo.status(vin).getOrNull() != null, "次数用完就恢复")

        val stop = backend.reply("/status", 403)
        assertEquals(403, assertIs<AppError.Http>(repo.status(vin).errorOrNull()).status)
        stop()
        assertTrue(repo.status(vin).getOrNull() != null)
    }

    @Test
    fun noResponseAndCancellation() = run { backend, repo ->
        backend.holdRequest("/status")
        val job = launch { repo.status(vin) }
        advanceTimeBy(600_000)
        assertTrue(job.isActive, "一直没有响应")
        job.cancelAndJoin()
        assertEquals(listOf("GET /vehicles/$vin/status"), backend.cancelled)
    }

    /** 原生一直不回调，或者取消之后才回调 */
    @Test
    fun nativeCallbacksCanBeMissingOrLate() = runTest {
        var emit: (String) -> Unit = {}
        val channel = FakeNativeChannel().onAsync("KRLocationModule.locate") { _, e -> emit = e }
        assertNull(withTimeoutOrNull(5_000) { channel.await("KRLocationModule", "missing") })
        val job = launch { channel.await("KRLocationModule", "locate") }
        runCurrent()
        job.cancelAndJoin()
        emit("""{"ok":true}""")
        assertTrue(job.isCancelled)
    }
}
