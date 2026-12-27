package com.carai.app.android.crash

import android.app.Application
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** 宿主在初始化任何 SDK 之前记一笔，共享层的 LaunchGuard 据此判断连续启动失败 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CrashCatcherTest {
    private val app = RuntimeEnvironment.getApplication()
    private val file = File(app.filesDir, "launch/failures")
    private val handler = Thread.getDefaultUncaughtExceptionHandler()

    @After
    fun restore() = Thread.setDefaultUncaughtExceptionHandler(handler)

    @Test
    fun marksEveryProcessStart() {
        CrashCatcher.install(app)
        assertEquals("1", file.readText())
        CrashCatcher.install(app)
        assertEquals("2", file.readText())
        file.writeText("bad")
        CrashCatcher.install(app)
        assertEquals("1", file.readText())
    }
}
