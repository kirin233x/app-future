package com.carai.app.core

import com.carai.app.core.log.FileLogOptions
import com.carai.app.core.log.FileLogSink
import com.carai.app.core.log.LogLevel
import com.carai.app.core.storage.InMemoryFileSystem
import com.carai.app.core.time.DateTimes
import com.carai.app.core.time.FixedClock
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

class FileLogTest {
    private val files = InMemoryFileSystem()
    private val clock = FixedClock(DateTimes.parse("2026-12-26 10:00:00")!!)
    private val sink = FileLogSink(files, clock, FileLogOptions(maxFileBytes = 100, maxFiles = 3, keepDays = 7))
    private fun names() = files.list(sink.dir).sorted()
    private fun write(message: String) {
        sink.log(LogLevel.INFO, "T", message, null)
        sink.flush()
    }

    @Test
    fun batchesWritesAndSkipsDebug() = runTest {
        sink.log(LogLevel.INFO, "T", "启动前", null)
        sink.start(backgroundScope)
        sink.log(LogLevel.DEBUG, "T", "调试", null)
        sink.log(LogLevel.ERROR, "T", "失败", IllegalStateException("用户 13812345678"))
        runCurrent()
        assertTrue(names().isEmpty(), "攒一会儿再写")
        advanceTimeBy(1_100)
        val text = files.readText("${sink.dir}/20261226-0.log")!!
        assertTrue("12-26 10:00:00.000 I/T: 启动前\n" in text && "E/T: 失败" in text && "IllegalStateException" in text)
        assertFalse("调试" in text)
        assertFalse("13812345678" in text, "异常信息也要脱敏")
    }

    @Test
    fun rotatesBySizeAndAge() {
        repeat(12) { write("x".repeat(90)) }
        assertEquals(listOf("20261226-10.log", "20261226-11.log", "20261226-9.log"), names(), "只留最新的 3 个，10 比 9 新")
        clock.current += 8.days
        write("新的一天")
        assertEquals(listOf("20270103-0.log"), names().filter { it.startsWith("2027") })
        write("x".repeat(100))
        write("再写就换文件，顺便清掉过期的")
        assertEquals(listOf("20270103-0.log", "20270103-1.log"), names())
    }

    @Test
    fun exportedFilesStopGrowing() {
        write("第一条")
        val exported = sink.export()
        assertEquals(listOf("${sink.dir}/20261226-0.log"), exported)
        val size = files.size(exported.single())
        write("导出之后")
        assertEquals(size, files.size(exported.single()))
        assertEquals(2, names().size)
        assertEquals(1, sink.export(maxBytes = 60).size, "超过上限时只要最新的")
        sink.clear()
        assertTrue(sink.export().isEmpty())
    }
}
