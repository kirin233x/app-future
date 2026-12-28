package com.carai.app.android.preview

import android.content.Intent
import android.view.View
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.host.PageStack
import com.carai.app.domain.AppConfig
import com.carai.app.domain.config.Flags
import com.carai.app.domain.genui.agent.LlmConfig
import com.carai.app.ui.router.Pages
import com.carai.app.ui.runtime.AppRuntime
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.Semaphore
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Robolectric

/**
 * 从网络到界面走一遍：本机的假模型按段回复，经过真实的网络层、回答协议，显示在助手页。
 * 回答是写好的，只证明显示和性能，**不能当作模型能力的验证**。
 * 每个场景会打印 `PERF`（指令数、每帧耗时），测量方法见 docs/guide/assistant-data.md 第 3 节。
 */
internal class AssistantStreamTest : PageTest() {
    private val graph get() = AppRuntime.graph
    private lateinit var server: ServerSocket
    private lateinit var original: LlmConfig
    @Volatile private var reply: List<String> = emptyList()
    @Volatile private var sent = false
    /** 发到第几段停下来，等 [resume] 再继续 */
    @Volatile private var pauseAt = -1
    private val resume = Semaphore(0)

    /** 正文 [text]，每段 [size] 个字 */
    private fun say(text: String, size: Int) = text.chunked(size).map { JSONObject().put("content", it) }

    /** 交出一组块，参数每段 [size] 个字 */
    private fun answer(blocks: List<JSONObject>, size: Int): List<JSONObject> {
        fun call(f: JSONObject, first: Boolean) = JSONObject().put("tool_calls", JSONArray().put(JSONObject().put("index", 0).put("function", f).apply { if (first) put("id", "c0").put("type", "function") }))
        val args = JSONObject().put("version", 1).put("blocks", JSONArray(blocks)).toString()
        return listOf(call(JSONObject().put("name", "answer").put("arguments", ""), true)) + args.chunked(size).map { call(JSONObject().put("arguments", it), false) }
    }

    @Before
    fun startModel() {
        server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            while (true) {
                val s = runCatching { server.accept() }.getOrNull() ?: return@thread
                s.use {
                    val input = it.getInputStream().buffered()
                    val head = StringBuilder()
                    while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar())
                    var left = Regex("(?i)content-length: (\\d+)").find(head)?.groupValues?.get(1)?.toInt() ?: 0
                    while (left > 0) left -= input.read(ByteArray(left)).coerceAtLeast(1)
                    val out = it.getOutputStream()
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n".toByteArray())
                    (reply + "[DONE]").forEachIndexed { i, d ->
                        if (i == pauseAt) resume.acquire()
                        out.write("data: $d\n\n".toByteArray()); out.flush(); Thread.sleep(4) }
                    sent = true
                }
            }
        }
        original = graph.config.llm
        useModel(LlmConfig("http://127.0.0.1:${server.localPort}", "k", "m"))
    }

    @After
    fun stopModel() {
        server.close()
        useModel(original)
        Flags.switches.forEach { graph.remoteConfig.override(it.name, null) }
    }

    /** 全进程共用一个 graph，配置只在启动时读一次，测试里直接换掉 */
    private fun useModel(c: LlmConfig) = AppConfig::class.java.getDeclaredField("llm").apply { isAccessible = true }.set(graph.config, c)

    private fun swipeUp(root: View) {
        val h = root.height / root.resources.displayMetrics.density
        gesture(root, 200f, h * 0.75f, 200f, h * 0.2f, 160)
    }

    /** 问一句，等到写完。[during] 在生成到一半时执行，两个回调里页面都还开着 */
    private fun ask(label: String, deltas: List<JSONObject>, during: (View, () -> List<String>) -> Unit = { _, _ -> }, check: (View, () -> List<String>) -> Unit) {
        reply = deltas.map { JSONObject().put("choices", JSONArray().put(JSONObject().put("delta", it))).toString() }
        sent = false
        prepare()
        // 上个用例的对话会作为历史显示出来，场景就不一样了
        graph.assistantSession().clear()
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, Pages.ASSISTANT).putExtra(PageStack.EXTRA_PARAMS, """{"q":"冬天续航掉得厉害有什么办法"}""")).setup()
        val root = controller.get().window.decorView
        System.getProperty("preview.size")?.takeIf { it.isNotBlank() }?.let { val (w, h) = it.split('x').map(String::toInt); resize(controller, w, h) }
        fun labels() = screenReaderNodes(root).map { it.label }
        advanceUntil { labels().any { it == "发送" } }
        advance(500)
        val (x, y) = position(root, "发送")
        perf = FrameMeter(label)
        gesture(root, x, y, x, y, 60)
        during(root, ::labels)
        val deadline = System.nanoTime() + 90_000_000_000
        while (!(sent && labels().any { it == "发送" }) && System.nanoTime() < deadline) advance(100)
        advance(600)
        val meter = perf!!.also { it.report() }
        perf = null
        save(root, "assistant_$label")
        // 已经显示的段落不会随着新文字或写完那一刻重新创建；去掉的只有「思考中」
        assertTrue("去掉了 ${meter.count("remove")} 个原生控件", meter.count("remove") < 60)
        check(root, ::labels)
        controller.pause().stop().destroy()
        advance(100)
    }

    @Test
    fun shortAnswer() = ask("short", say("低温会让电池活性下降，出发前先预热电池和座舱，行驶中用座椅加热代替空调，就能少掉一些。", 4)) { _, labels -> assertTrue("${labels()}", labels().any { it.startsWith("低温会") }) }

    /** 1 万字：标题、列表、表格、代码各占四分之一 */
    @Test
    fun longAnswer() {
        val parts = listOf(
            { i: Int -> "## 第 $i 节\n\n冬天出门前先给电池预热，再上路会更省电，充电也更快。\n\n" },
            { i: Int -> "- 第 $i 条，座椅加热比空调省电\n- 胎压低了要补气\n- 停在室内更好\n\n" },
            { i: Int -> "| 项目 | 数值 |\n|---|---|\n| 第 $i 行 | 12 |\n| 胎压 | 240 |\n\n" },
            { i: Int -> "```\nval n$i = range(12)\nprintln(n$i)\n```\n\n" },
        )
        val text = buildString { var i = 0; while (length < 10_000) { append(parts[i % 4](i)); i++ } } + "全部说完了"
        pauseAt = 400
        ask("long", say(text, 8), during = { root, labels ->
            // 超过一屏后用户往下划，后面的字继续来也不会被拉回开头
            advanceUntil { labels().none { "冬天续航" in it } }
            advance(500)
            assertTrue("停在回答的开头：${labels()}", labels().any { it == "第 0 节" })
            repeat(3) { swipeUp(root); advance(300) }
            assertTrue("还在生成", labels().any { it == "停止回答" })
            resume.release()
            advanceUntil { sent }
            assertTrue("应当停在划到的地方：${labels()}", labels().none { it == "第 0 节" })
        }) { _, _ -> }
    }

    /** 20 块，文字和卡片各一半 */
    @Test
    fun mixedAnswer() {
        val blocks = (0 until 20).map { i ->
            if (i % 2 == 0) JSONObject().put("id", "t$i").put("type", "markdown").put("text", "第 **$i** 段说明文字")
            else JSONObject().put("id", "c$i").put("type", "card").put("node", JSONObject().put("type", "StatusBadge").put("props", JSONObject().put("text", "状态${'a' + i}").put("status", "success")))
        }
        ask("mixed", answer(blocks, 8)) { root, labels ->
            repeat(4) { swipeUp(root); advance(900) }
            assertTrue("${labels()}", labels().any { "第 18 段说明文字" in it } && labels().any { "状态t" in it })
        }
    }

    /** 代码有几行显示几行；太长的行横着划，不折行 */
    @Test
    fun codeShowsEveryLine() {
        fun code(first: String) = "```\n$first\nprintln(range)\n```\n\n"
        ask("code", say(code("val range = 12") + code("val range = estimate(battery, temperature, climate, seats, tires)") + "说完了", 3)) { root, _ ->
            val heights = screenReaderNodes(root).filter { "println(range)" in it.label }.map { Regex("×(\\d+)").find("$it")!!.groupValues[1].toInt() }
            assertEquals("$heights", 2, heights.size)
            assertTrue("$heights", heights.all { it in 30..50 })
        }
    }

    /** 打开存满的历史：只画看得见的几条 */
    @Test
    fun fullHistory() {
        prepare()
        val session = graph.assistantSession()
        runBlocking { repeat(20) { session.send("今天开了多少公里") } }
        val controller = Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, Pages.ASSISTANT)).setup()
        val root = controller.get().window.decorView
        advance(16)
        perf = FrameMeter("history")
        advanceUntil { screenReaderNodes(root).any { it.label.startsWith("今天开了") } }
        advance(1_500)
        perf?.report()
        perf = FrameMeter("history_scroll")
        gesture(root, 200f, 200f, 200f, 700f, 160)
        advance(1_500)
        perf?.report()
        perf = null
        val shown = screenReaderNodes(root).count { it.label.startsWith("今天开了") }
        assertTrue("屏幕上 $shown 条", shown in 1..10)
        controller.pause().stop().destroy()
        advance(100)
        session.clear()
    }

    /** 新排版关掉以后：没有标记，只剩文字 */
    @Test
    fun plainTextWhenMarkdownIsOff() {
        graph.remoteConfig.override(Flags.ASSISTANT_MARKDOWN.name, "false")
        ask("plain", say("## 建议\n\n先**预热**再出发", 4)) { _, labels ->
            assertEquals(1, labels().count { "建议" in it && "先预热再出发" in it })
            assertTrue(labels().none { "**" in it || "##" in it })
        }
    }
}
