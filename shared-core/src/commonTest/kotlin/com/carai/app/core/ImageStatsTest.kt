package com.carai.app.core

import com.carai.app.core.perf.ImageStats
import com.carai.app.core.perf.PerfMonitor
import com.carai.app.core.time.FixedClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.Instant

class ImageStatsTest {
    private val perf = PerfMonitor(FixedClock(Instant.parse("2026-12-27T00:00:00Z"))) { _, _ -> }
    private val stats = ImageStats("home", perf)
    private val records get() = perf.records.value

    @Test
    fun onePagePutsItsImagesInOneRecord() {
        stats.flush()
        assertEquals(emptyList(), records, "没有图片的页面不上报")
        stats.loaded(300, 512, 512, fast = false)
        stats.gone(512, 512)
        stats.loaded(20, 256, 256, fast = true)
        stats.loaded(40, 256, 256, fast = true)
        stats.failed(offline = true)
        stats.failed(offline = false)
        stats.flush()
        stats.flush()
        val r = records.single()
        assertEquals(120, r.durationMs)
        assertEquals(mapOf("page" to "home", "loaded" to 3, "fast" to 2, "failed" to 2, "offline" to 1, "max_ms" to 300L, "max_kb" to 1024L, "peak_kb" to 1024L), r.params)
    }

    @Test
    fun longListsReportInBatches() {
        repeat(ImageStats.BATCH * 2 + 1) { stats.loaded(10, 256, 256, fast = true) }
        assertEquals(2, records.size)
        assertEquals(ImageStats.BATCH * 2 * 256L, records.last().params["peak_kb"], "还在显示的继续算")
    }
}
