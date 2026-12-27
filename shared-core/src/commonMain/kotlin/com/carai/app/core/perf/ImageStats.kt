package com.carai.app.core.perf

/**
 * 一个页面上图片的加载情况。图片太多，不逐张上报：离开页面时，或者每满 [BATCH] 张，汇总成一条 `perf_image`。
 * 由 `AppImage` 汇报，每个页面一份，在 [PageLoad.images]。
 */
class ImageStats(private val page: String, private val perf: PerfMonitor) {
    private var loaded = 0
    private var fast = 0
    private var failed = 0
    private var offline = 0
    private var totalMs = 0L
    private var maxMs = 0L
    private var maxPixels = 0L
    /** 正在显示的图片一共多少像素；换批次时不清零 */
    private var pixels = 0L
    private var peakPixels = 0L

    /** [fast]：几十毫秒内就出来了，基本是命中缓存 */
    fun loaded(durationMs: Long, width: Int, height: Int, fast: Boolean) {
        loaded++
        if (fast) this.fast++
        totalMs += durationMs
        maxMs = maxOf(maxMs, durationMs)
        val size = width.toLong() * height
        maxPixels = maxOf(maxPixels, size)
        pixels += size
        peakPixels = maxOf(peakPixels, pixels)
        if (loaded + failed >= BATCH) flush()
    }

    /** [offline]：失败时没有网络，不是图片本身的问题 */
    fun failed(offline: Boolean) {
        failed++
        if (offline) this.offline++
        if (loaded + failed >= BATCH) flush()
    }

    /** 一张已经显示的图片离开界面 */
    fun gone(width: Int, height: Int) { pixels -= width.toLong() * height }

    fun flush() {
        if (loaded + failed == 0) return
        perf.record(
            PerfMonitor.IMAGE, if (loaded == 0) 0 else totalMs / loaded,
            mapOf(
                "page" to page, "loaded" to loaded, "fast" to fast, "failed" to failed, "offline" to offline, "max_ms" to maxMs,
                // 每像素 4 字节估算，单位 KB
                "max_kb" to maxPixels / 256, "peak_kb" to peakPixels / 256,
            ),
        )
        loaded = 0; fast = 0; failed = 0; offline = 0; totalMs = 0; maxMs = 0; maxPixels = 0
        peakPixels = pixels
    }

    companion object { const val BATCH = 50 }
}
