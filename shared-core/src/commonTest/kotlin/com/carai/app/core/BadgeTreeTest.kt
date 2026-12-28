package com.carai.app.core

import com.carai.app.core.badge.BadgeTree
import com.carai.app.core.badge.BadgeValue
import com.carai.app.core.recent.SeenRecords
import com.carai.app.core.storage.AccountStores
import com.carai.app.core.storage.InMemoryKeyValueStoreFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class BadgeTreeTest {
    private var user: String? = "u1"
    private val accounts = AccountStores(InMemoryKeyValueStoreFactory()::open) { user }
    private fun seen() = SeenRecords(accounts)

    @Test
    fun parentsFollowTheirChildren() = runTest {
        val tree = BadgeTree(seen())
        val messages = MutableStateFlow(3)
        val orders = MutableStateFlow(2)
        val got = mutableListOf<String?>()
        backgroundScope.launch { tree.of("me").collect { got += it.text } }
        runCurrent()
        tree.count("me/messages", messages); runCurrent()
        tree.count("me/orders", orders); runCurrent()
        tree.news("me/assistant"); runCurrent()
        // 名字前缀相同但不是下级
        tree.count("mess", MutableStateFlow(9)); runCurrent()
        messages.value = 0; runCurrent()
        orders.value = 0; runCurrent()
        tree.opened("me/assistant"); runCurrent()
        assertEquals(listOf(null, "3", "5", "5", "2", "", null), got)
        assertEquals(BadgeValue(), tree.of("me/messages").first())
    }

    @Test
    fun registeringAgainDoesNotCountTwice() = runTest {
        val tree = BadgeTree(seen())
        val unread = MutableStateFlow(4)
        tree.count("me/messages", unread)
        tree.count("me/messages", unread)
        assertEquals("4", tree.of("me").first().text)
        unread.value = 120
        assertEquals("99+", tree.of("me").first().text)
    }

    @Test
    fun recordsBelongToTheAccountAndVersion() = runTest {
        val seen = seen()
        val tree = BadgeTree(seen)
        tree.news("me/assistant")
        tree.opened("me/assistant")
        assertEquals(null, tree.of("me").first().text)

        user = "u2"
        seen.onUserChanged()
        assertEquals("", tree.of("me").first().text, "另一个账号没看过")
        user = "u1"
        seen.onUserChanged()
        assertEquals(null, tree.of("me").first().text)

        val updated = BadgeTree(seen())
        updated.news("me/assistant", version = 2)
        assertEquals("", updated.of("me").first().text, "新版本重新提示，重启后之前的记录还在")
    }

    @Test
    fun oneGuidePerLaunch() {
        val seen = seen()
        assertTrue(seen.canGuide("car"))
        seen.guideShown("car")
        assertFalse(seen.canGuide("mall"), "同一次启动不再出第二个")
        val next = seen()
        assertFalse(next.canGuide("car"))
        assertTrue(next.canGuide("mall"))
        assertTrue(next.canGuide("car", version = 2))
    }
}
