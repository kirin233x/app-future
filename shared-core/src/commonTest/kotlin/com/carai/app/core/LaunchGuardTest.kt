package com.carai.app.core

import com.carai.app.core.startup.LaunchGuard
import com.carai.app.core.startup.LaunchMode
import com.carai.app.core.storage.InMemoryFileSystem
import com.carai.app.core.storage.Paths
import kotlin.test.Test
import kotlin.test.assertEquals

class LaunchGuardTest {
    private val files = InMemoryFileSystem()
    private val path = Paths.join(files.filesDir, LaunchGuard.FILE)
    private var version = "1.0/1"

    private fun hostStarts() = files.writeText(path, "${(files.readText(path)?.toIntOrNull() ?: 0) + 1}")

    /** 一次启动：宿主先记一笔，共享层接手，[then] 之后进程消失 */
    private fun launch(then: LaunchGuard.() -> Unit = {}): LaunchMode {
        hostStarts()
        return LaunchGuard(files) { version }.run { begin(); mode.value.also { then() } }
    }

    private val opened: LaunchGuard.() -> Unit = { ready(); opened() }

    @Test
    fun failsInARowThenStepsDown() {
        assertEquals(LaunchMode.NORMAL, launch(opened), "第一次安装")
        assertEquals(LaunchMode.NORMAL, launch(opened), "失败过一次")
        assertEquals(LaunchMode.VERIFIED_CONFIG, launch(opened))
        assertEquals(LaunchMode.SAFE, launch(opened))
        assertEquals(LaunchMode.SAFE, launch { ready(); opened(); healthy() })
        assertEquals(LaunchMode.VERIFIED_CONFIG, launch { ready(); opened(); healthy() }, "安全模式里正常，下次先试验证过的配置")
        assertEquals(LaunchMode.NORMAL, launch())
    }

    @Test
    fun countsCrashesBeforeTheSharedLayerStarts() {
        launch { ready(); opened(); healthy() }
        repeat(3) { hostStarts() }
        assertEquals(LaunchMode.SAFE, launch())
    }

    @Test
    fun crashingInSharedInitCounts() {
        repeat(3) { launch() }
        assertEquals(LaunchMode.SAFE, launch())
    }

    @Test
    fun backgroundLaunchAndLeavingAreNotFailures() {
        repeat(5) { assertEquals(LaunchMode.NORMAL, launch { ready() }, "后台拉起后被系统回收") }
        repeat(5) { assertEquals(LaunchMode.NORMAL, launch { ready(); opened(); left() }, "刚打开就划掉") }
        // 中间夹着后台拉起，之前的失败仍然算数
        launch(opened); launch { ready() }; launch(opened); launch { ready() }; launch(opened)
        assertEquals(LaunchMode.SAFE, launch { ready() })
    }

    @Test
    fun leavingABrokenPageIsAFailure() {
        repeat(3) { launch { ready(); opened(); crashed(); healthy(); left() } }
        assertEquals(LaunchMode.SAFE, launch())
    }

    @Test
    fun newVersionStartsOver() {
        repeat(3) { launch(opened) }
        version = "1.0/2"
        assertEquals(LaunchMode.NORMAL, launch(opened))
        assertEquals(LaunchMode.NORMAL, launch(opened))
    }

    @Test
    fun exitingSafeModeIsWatchedAgain() {
        repeat(3) { launch(opened) }
        launch { ready(); opened(); exitSafeMode(); opened() }
        assertEquals(LaunchMode.SAFE, launch { ready(); opened(); exitSafeMode(); opened(); healthy() }, "恢复后又崩溃")
        assertEquals(LaunchMode.NORMAL, launch())
    }

    /** 文件坏了、写不进去时当作正常启动，不能反过来把用户挡在外面 */
    @Test
    fun brokenFileMeansNormal() {
        launch(opened)
        files.writeText(path, "x")
        assertEquals(LaunchMode.NORMAL, LaunchGuard(files) { version }.apply { begin() }.mode.value)
    }
}
