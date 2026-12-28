package com.carai.app.android.preview

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.host.PageStack
import com.carai.app.core.theme.FontSizeMode
import com.carai.app.core.theme.ThemeMode
import com.carai.app.ui.runtime.AppRuntime
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.robolectric.Robolectric
import java.io.File

/**
 * 代表页面和基线截图比较，用 `scripts/baseline.sh` 运行。基线在 `src/test/baselines/`，**只能由人看过差别后更新**，
 * 这里不会写它。平时跑测试时跳过：别的测试会留下点赞、已读等状态，影响画面。
 */
internal class VisualBaselineTest : PageTest() {
    private val problems = mutableListOf<String>()

    @Test
    fun light() = compare("light") {}

    @Test
    fun dark() = compare("dark") { AppRuntime.graph.core.theme.setMode(ThemeMode.DARK) }

    @Test
    fun largeFont() = compare("font") { AppRuntime.graph.core.theme.setFontSize(FontSizeMode.XLARGE) }

    @Test
    fun largeScreen() = compare("wide", 890 to 626) {}

    private fun compare(variant: String, size: Pair<Int, Int>? = null, setUp: () -> Unit) {
        assumeTrue("用 scripts/baseline.sh 运行", System.getProperty("preview.baseline") == "1")
        prepare()
        setUp()
        listOf("community" to ("home" to """{"tab":"community"}"""), "car" to ("home" to """{"tab":"car"}"""), "login" to ("login" to "{}")).forEach { (name, page) ->
            val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, page.first).putExtra(PageStack.EXTRA_PARAMS, page.second)).setup()
            size?.let { (w, h) -> resize(controller, w, h) }
            advance(5_000)
            // 光标一直在闪
            fields(controller.get().window.decorView).forEach { it.isCursorVisible = false }
            check("$name-$variant") { screenshot(controller.get().window.decorView) }
            controller.pause().stop().destroy()
            advance(100)
        }
        problems.forEach { println("BASELINE $it") }
        assertEquals("看 androidApp/build/baselines/ 里的对比图", "", problems.joinToString("\n"))
    }

    private fun check(name: String, screenshot: () -> Bitmap) {
        // 存 1 倍图，仓库里不放太大的文件
        fun shoot() = screenshot().let { val density = it.density / 160f; Bitmap.createScaledBitmap(it, (it.width / density).toInt(), (it.height / density).toInt(), true) }
        val file = File("src/test/baselines/$name.png")
        val old = if (file.exists()) BitmapFactory.decodeFile(file.path) else null
        var new = shoot()
        // 机器慢时页面可能还没画完（例如输入框的焦点边框）：有差别就再等等重截，标准不变，最后仍然要一致
        for (i in 1..LATE_TRIES) {
            if (old == null || BitmapDiff.of(old, new).pixels == 0) break
            advance(1_000)
            new = shoot()
        }
        write(new, File(OUT, "$name.png"))
        if (old == null) { problems += "$name 没有基线"; return }
        val diff = BitmapDiff.of(old, new)
        if (diff.pixels == 0) return
        write(diff.picture, File(OUT, "$name-diff.png"))
        problems += "$name 有 ${diff.pixels} 个像素不一样"
    }

    private companion object {
        val OUT = File("build/baselines")
        const val LATE_TRIES = 5
    }
}
