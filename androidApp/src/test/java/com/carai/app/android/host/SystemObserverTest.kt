package com.carai.app.android.host

import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Looper
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SystemObserverTest {
    /** 内存提醒是事件：同一级连续来也要各推一条，不能像网络、深色那样去重；界面隐藏不算内存紧张 */
    @Test
    fun memoryWarningsAreNotDeduplicated() {
        val app = RuntimeEnvironment.getApplication()
        HostRuntime::class.java.getDeclaredField("app").apply { isAccessible = true }.set(HostRuntime, app)
        val events = mutableListOf<JSONObject>()
        SystemObserver.start { events += it }
        shadowOf(Looper.getMainLooper()).idle()
        events.clear()
        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertTrue(events.isEmpty())
        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        repeat(2) { app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE) }
        app.onLowMemory()
        assertEquals(listOf("low", "critical", "critical", "critical"), events.map { it.getString("memory") })
        assertTrue(events.all { it.getString("event") == "progress" })
        SystemObserver.stop()
    }
}
