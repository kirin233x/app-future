package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.lifecycle.AppLifecycle
import com.carai.app.core.net.NetworkMonitor
import com.carai.app.core.net.socket.FakeSocketEngine
import com.carai.app.core.net.socket.SocketClient
import com.carai.app.core.net.socket.SocketEvent
import com.carai.app.core.net.socket.SocketRequest
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.message.AppMessage
import com.carai.app.domain.message.MessageType
import com.carai.app.domain.realtime.RealtimeDispatcher
import com.carai.app.domain.router.GuardPages
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.domain.support.FaultyBackend
import com.carai.app.domain.vehicle.ControlCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** 旧响应晚到、重复推送、断线重连后，界面上的数据不能退回旧的 */
@OptIn(ExperimentalCoroutinesApi::class)
class DataSyncTest {
    private val backend = FaultyBackend()
    private val graph = AppGraph(CoreGraph.forTest(httpEngine = backend), AppConfig(useMockApi = false)).apply { onAppStart(GuardPages("login", "agreement", "bind")) }
    private val vehicles get() = graph.vehicles
    private val messages get() = graph.message.messages

    private suspend fun signIn() {
        graph.sessionManager.login(Session("mock-token-u1", user = User("u1", "u1")))
        vehicles.refresh()
        vehicles.refreshStatus()
    }

    private fun message(id: String) = AppMessage(id = id, type = MessageType.COMMENT.id, title = "t", content = "c", createdAtMillis = graph.clock.nowMillis())

    /** 切换车辆、回到页面时，刚取过的车况直接用；旧了才静默更新，一辆车一份 */
    @Test
    fun recentStatusIsReusedPerCar() = runTest {
        signIn()
        fun asked() = backend.requests.count { "/status" in it }
        val start = asked()
        repeat(3) { assertNotNull(vehicles.freshenStatus(60_000).getOrNull()) }
        assertEquals(start, asked(), "刚取过，不用请求")
        vehicles.freshenStatus(0)
        assertEquals(start + 1, asked(), "旧了要更新")
        val first = assertNotNull(vehicles.garage.value.current).vin
        vehicles.bind("LTESTCAR000000001")
        val second = assertNotNull(vehicles.garage.value.current).vin
        assertTrue(first != second)
        vehicles.freshenStatus(60_000)
        val both = asked()
        vehicles.select(first); assertEquals(first, vehicles.freshenStatus(60_000).getOrNull()?.vin)
        vehicles.select(second); assertEquals(second, vehicles.freshenStatus(60_000).getOrNull()?.vin)
        assertEquals(both, asked(), "两辆都取过，来回切不请求")
    }

    /** 控车前发出的车况请求还在路上，控车成功后不能拿它当结果 */
    @Test
    fun controlShowsTheStatusAfterTheCommand() = runTest {
        signIn()
        val before = assertNotNull(vehicles.status.value)
        val command = if (before.locked) ControlCommand.AC_ON else ControlCommand.LOCK
        val late = backend.holdResponse("/status", times = 1)
        val old = async { vehicles.refreshStatus() }
        runCurrent()
        val done = async { vehicles.control(command) }
        testScheduler.advanceTimeBy(5_000); runCurrent()
        assertTrue(done.isCompleted, "不能等旧请求")
        val after = assertNotNull(done.await().getOrNull())
        assertTrue(if (command == ControlCommand.LOCK) after.locked else after.acOn)
        late.release()
        old.await()
        assertEquals(after, vehicles.status.value, "旧响应晚到不能盖掉")
    }

    @Test
    fun lateGarageDoesNotUndoBind() = runTest {
        signIn()
        val late = backend.holdResponse("GET /vehicles", times = 1)
        val old = async { vehicles.refresh() }
        runCurrent()
        val bound = assertNotNull(vehicles.bind("LCARA100000000009").getOrNull()).vin
        late.release()
        assertTrue(old.await().getOrNull()!!.vehicles.any { it.vin == bound })
        assertEquals(bound, vehicles.garage.value.current?.vin)
    }

    @Test
    fun lateUnreadDoesNotRestoreReadMessages() = runTest {
        signIn()
        messages.refreshUnread()
        val late = backend.holdResponse("/messages/unread", times = 1)
        val old = async { messages.refreshUnread() }
        runCurrent()
        messages.markAllRead()
        late.release()
        old.await()
        assertTrue(messages.unread.value.isEmpty(), "${messages.unread.value}")
    }

    @Test
    fun repeatedPushCountsOnce() = runTest {
        signIn()
        messages.receive(message("m1"))
        messages.receive(message("m1"))
        assertEquals(1, messages.unread.value[MessageType.COMMENT])
    }

    /** 推送来得比刷新快：合并成最后再刷一次；刷新车况时消息照常处理 */
    @Test
    fun pushesAreMergedAndDoNotBlockMessages() = runTest {
        val engine = FakeSocketEngine()
        val client = SocketClient(engine, flowOf("u1"), AppLifecycle(graph.clock), NetworkMonitor()) { SocketRequest("wss://x") }
        var vehicle = 0
        var unread = 0
        val received = mutableListOf<String>()
        val gate = CompletableDeferred<Unit>()
        val dispatcher = RealtimeDispatcher(client, onMessage = { received += it.id }, onUnreadChanged = { unread++ }) { vehicle++; gate.await() }
        val job = launch { launch { dispatcher.run() }; client.start(this) }
        runCurrent()
        assertEquals(1 to 1, vehicle to unread, "连上先补一次")
        repeat(20) { engine.last.emit(SocketEvent.Text("""{"type":"vehicle_status"}""")) }
        engine.last.emit(SocketEvent.Text("""{"type":"message","data":{"id":"m1","type":"comment","title":"t","content":"c","createdAtMillis":1}}"""))
        runCurrent()
        assertEquals(listOf("m1"), received)
        assertEquals(2, unread)
        assertEquals(1, vehicle)
        gate.complete(Unit)
        runCurrent()
        assertEquals(2, vehicle, "20 次推送只再刷一次")
        job.cancel()
    }
}
