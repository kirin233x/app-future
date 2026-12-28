package com.carai.app.android.preview

import android.content.Intent
import android.hardware.biometrics.BiometricManager
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.host.PageStack
import com.carai.app.ui.router.Pages
import com.carai.app.ui.runtime.AppRuntime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/** 没有录入指纹的手机：解锁前只有界面上的确认。Robolectric 默认报「未知」，按规则会直接拒绝 */
@Implements(BiometricManager::class)
internal class NoFingerprint {
    @Implementation
    fun canAuthenticate(@Suppress("UNUSED_PARAMETER") authenticators: Int): Int = BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED
}

/** 从点按钮开始走一遍：断网时两次解锁都没发出去 → 车辆控制页出现提醒 → 点「已解决」收起 */
@Config(shadows = [NoFingerprint::class])
internal class UnlockNoticeCardTest : PageTest() {
    private val graph get() = AppRuntime.graph

    @After
    fun restore() {
        graph.core.network.simulateOffline(false)
        graph.car.unlockNotice.setEnabled(false)
    }

    @Test
    fun twoFailuresShowOneCard() {
        prepare()
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, Pages.VEHICLE_CONTROL)).setup()
        val root = controller.get().window.decorView
        fun labels() = screenReaderNodes(root).map { it.label }
        fun tap(match: (String) -> Boolean) {
            advanceUntil { screenReaderNodes(root).any { it.clickable && match(it.label) } }
            val (x, y) = position(root, screenReaderNodes(root).last { it.clickable && match(it.label) }.label)
            gesture(root, x, y, x, y, 60)
            advance(600)
        }
        advanceUntil { labels().any { "已上锁" in it } }
        advance(1_500)
        graph.car.unlockNotice.setEnabled(true)
        graph.core.network.simulateOffline(true)
        val before = graph.car.unlockNotice.stats.shown
        for (n in 1..2) {
            assertTrue("${n - 1} 次失败不提醒", labels().none { "解锁失败了" in it })
            tap { "已上锁" in it }
            tap { it.startsWith("确定") }
            advanceUntil { graph.vehicles.traces().count { it.detail.isNotEmpty() || it.cause != null } >= n }
            advance(3_000)
        }
        advanceUntil { labels().any { "解锁失败了 2 次" in it } }
        assertTrue("${labels()}", labels().any { "手机当时连不上网络" in it })
        save(root, "unlock_notice")
        assertEquals(before + 1, graph.car.unlockNotice.stats.shown)
        tap { it.startsWith("已解决") }
        assertTrue(labels().none { "解锁失败了" in it })
        controller.pause().stop().destroy()
        advance(100)
    }
}
