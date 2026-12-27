package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.json.AppJson
import com.carai.app.core.notify.FakeNotificationService
import com.carai.app.core.notify.NotificationService
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.router.GuardPages
import com.carai.app.core.storage.InMemoryKeyValueStoreFactory
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.KeyValueStoreFactory
import com.carai.app.core.storage.KvIds
import com.carai.app.domain.message.MessageType
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import com.carai.app.domain.support.FaultyBackend
import com.carai.app.domain.vehicle.VehicleStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 真的用两条线程：让先发出的那次停在「已经允许写入、还没写完」的位置，后发出的那次整个做完，再放行前一次。
 * 不靠运气撞上：停在哪里由 [Pause] 决定，每次运行的顺序都一样。
 */
class StateRaceTest {
    /** 第一次碰到 [match] 的那条线程停住，直到 [release] */
    private class Pause {
        private val match = MutableStateFlow<String?>(null)
        private val reached = MutableStateFlow(false)
        private val open = MutableStateFlow(false)

        fun arm(key: String) { match.value = key }
        fun hit(key: String) {
            val m = match.value ?: return
            if (m !in key || !match.compareAndSet(m, null)) return
            reached.value = true
            while (!open.value) Unit
        }
        suspend fun awaitReached() = withTimeout(10_000) { reached.first { it } }
        fun release() { open.value = true }
    }

    private val pause = Pause()
    private val disk = InMemoryKeyValueStoreFactory()
    private val badge = object : NotificationService by FakeNotificationService() {
        var count = 0
        override fun setBadge(count: Int) { pause.hit("badge"); this.count = count }
    }
    private val backend = FaultyBackend()
    private val graph = AppGraph(
        CoreGraph.forTest(httpEngine = backend, notificationService = badge, kvFactory = object : KeyValueStoreFactory {
            override fun open(id: String): KeyValueStore {
                val inner = disk.open(id)
                return object : KeyValueStore by inner {
                    override fun getString(key: String) = inner.getString(key).also { pause.hit("get $key") }
                    override fun putString(key: String, value: String) { pause.hit("put $key"); inner.putString(key, value) }
                }
            }
        }),
        AppConfig(useMockApi = false),
    ).apply { onAppStart(GuardPages("login", "agreement", "bind")) }
    private val vehicles get() = graph.vehicles

    private suspend fun signIn(user: String = "u1") {
        graph.sessionManager.login(Session("mock-token-$user", user = User(user, user)))
        vehicles.refresh()
        vehicles.refreshStatus()
    }

    private fun test(block: suspend CoroutineScope.() -> Unit) = runTest {
        signIn()
        withContext(Dispatchers.Default, block)
    }

    private fun serverSays(status: VehicleStatus) =
        backend.reply("/status", 200, """{"code":0,"data":${AppJson.encodeToString(VehicleStatus.serializer(), status)}}""", times = 1)

    private fun cachedStatuses() = graph.core.kv(KvIds.CACHE).let { kv -> kv.keys().filter { "status:" in it }.map { kv.getString(it).orEmpty() } }

    @Test
    fun olderStatusCannotLandAfterTheNewer() = test {
        val before = vehicles.status.value!!
        serverSays(before.copy(batteryPercent = 11))
        pause.arm("put @u1:vehicle:status:")
        val old = async { vehicles.refreshStatus(fresh = true) }
        pause.awaitReached()
        serverSays(before.copy(batteryPercent = 22))
        assertEquals(22, vehicles.refreshStatus(fresh = true).getOrNull()?.batteryPercent)
        pause.release()
        old.await()
        assertEquals(22, vehicles.status.value?.batteryPercent)
        assertTrue("\"batteryPercent\":22" in cachedStatuses().single(), "下次打开先显示的也要是新的")
    }

    @Test
    fun olderGarageCannotUndoABind() = test {
        pause.arm("get current_vin")
        val old = async { vehicles.refresh() }
        pause.awaitReached()
        val bound = assertNotNull(vehicles.bind("LCARA100000000009").getOrNull()).vin
        pause.release()
        assertTrue(old.await().getOrNull()!!.vehicles.any { it.vin == bound })
        assertEquals(bound, vehicles.garage.value.current?.vin)
    }

    /** 旧账号的结果写到一半，另一条线程换了账号 */
    @Test
    fun oldAccountCannotTouchTheNewOne() = test {
        pause.arm("put @u1:vehicle:status:")
        val old = async { vehicles.refreshStatus(fresh = true) }
        pause.awaitReached()
        graph.sessionManager.logout()
        signIn("u2")
        val garage = vehicles.garage.value
        val status = vehicles.status.value
        assertTrue(garage.vehicles.isNotEmpty() && status != null)
        pause.release()
        old.await()
        assertEquals(garage, vehicles.garage.value)
        assertEquals(status, vehicles.status.value)
        assertTrue(graph.core.kv(KvIds.CACHE).keys().none { it.startsWith("@u1") }, "退出后不能又写回旧账号的车况")
    }

    @Test
    fun badgeAlwaysMatchesTheUnreadCount() = test {
        pause.arm("badge")
        val old = async { graph.message.messages.refreshUnread() }
        pause.awaitReached()
        graph.message.messages.markAllRead()
        pause.release()
        old.await()
        assertEquals(emptyMap<MessageType, Int>(), graph.message.messages.unread.value)
        assertEquals(0, badge.count)
    }
}
