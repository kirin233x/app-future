package com.carai.app.domain.genui

import com.carai.app.core.CoreGraph
import com.carai.app.core.json.AppJson
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.AppConfig
import com.carai.app.domain.AppGraph
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

class OpsCardTest {
    private fun parse(json: String) = OpsCard.parse(AppJson.parseToJsonElement(json))
    private fun card(ui: String, data: String = "{}", version: String = "1") = parse("""{"version":$version,"id":"a","ui":$ui,"data":$data}""")
    private fun button(action: String) = card("""{"type":"Button","props":{"label":"去看看"},"action":$action}""")
    private fun link(url: String) = button("""{"tool":"open_link","args":{"link":"$url"}}""")
    private fun nested(depth: Int) = """{"type":"Column","children":[""".repeat(depth) + """{"type":"Text","props":{"text":"a"}}""" + "]}".repeat(depth)

    @Test
    fun theMockFloorIsShown() = runTest {
        val home = AppGraph(CoreGraph.forTest(), AppConfig()).service.serviceRepository.home().getOrNull()
        val result = OpsCard.parse(home?.floor)
        assertEquals("winter_check", assertNotNull(result.card, result.reason).id)
    }

    @Test
    fun digitsAreKeptAndLinksWork() {
        assertNotNull(card("""{"type":"Text","props":{"text":"满 300 减 50，剩 {{n}} 张"}}""", """{"n":5}""").card)
        assertNotNull(link("carai://booking").card)
        assertNotNull(link("https://example.com").card)
        assertTrue(OpsCard.parse(null).let { it.card == null && it.reason.isEmpty() }, "没下发不算出错")
    }

    /** 每种错误都是整块不显示，并说明原因 */
    @Test
    fun anyProblemHidesTheWholeCard() {
        val text = """{"type":"Text","props":{"text":"a"}}"""
        val list = """{"type":"List","props":{"source":"${'$'}ref:rows"},"children":[{"type":"ListItem","props":{"title":"{{item.name}}"}}]}"""
        var deep: JsonElement = JsonArray(emptyList())
        repeat(100_000) { deep = JsonArray(listOf(deep)) }
        val bad = mapOf(
            "不是对象" to parse("[1]"), "没有版本" to parse("""{"id":"a","ui":$text}"""), "版本太新" to card(text, version = "${OpsCard.VERSION + 1}"), "版本不是数字" to card(text, version = "\"x\""),
            "没有 id" to parse("""{"version":1,"ui":$text}"""), "没有界面" to parse("""{"version":1,"id":"a"}"""),
            "不认识的组件" to card("""{"type":"Column","children":[$text,{"type":"Video"}]}"""), "带子节点的未知组件" to card("""{"type":"Tabs","children":[$text]}"""),
            "车控面板" to card("""{"type":"VehicleControlPanel","props":{"command":"unlock"}}"""), "不认识的属性" to card("""{"type":"Text","props":{"text":"a","color":"red"}}"""),
            "缺少必填" to card("""{"type":"Column","children":[$text,{"type":"Text"}]}"""), "嵌套太深" to card(nested(8)), "嵌套极深" to OpsCard.parse(deep),
            "节点太多" to card("""{"type":"Column","children":[${List(70) { text }.joinToString(",")}]}"""), "太大" to card("""{"type":"Text","props":{"text":"${"长".repeat(20_000)}"}}"""),
            "控车动作" to button("""{"tool":"vehicle_control","args":{"command":"unlock"}}"""), "助手的功能" to button("""{"tool":"vehicle_unlock"}"""), "没有链接" to button("""{"tool":"open_link"}"""),
            "多余参数" to button("""{"tool":"open_link","args":{"link":"carai://a","x":"1"}}"""),
            "脚本" to link("javascript:alert(1)"), "文件" to link("file:///data/a"), "明文网页" to link("http://example.com"), "拨号" to link("tel:110"), "空链接" to link(""),
            "引用不存在" to card("""{"type":"Text","props":{"text":"{{price}} 元"}}"""), "引用了一整块" to card("""{"type":"Text","props":{"text":"{{a}}"}}""", """{"a":{"b":1}}"""),
            "列表没有数据" to card(list), "列表是空的" to card(list, """{"rows":[]}"""), "列表里有一项缺字段" to card(list, """{"rows":[{"name":"a"},{}]}"""),
            "数值不是数字" to card("""{"type":"Gauge","props":{"label":"a","value":"${'$'}ref:v"}}""", """{"v":"高"}"""),
        )
        bad.forEach { (why, result) ->
            assertNull(result.card, why)
            assertTrue(result.reason.isNotEmpty(), why)
        }
    }

    /** 业务模块的组件只给助手用，运营楼层不会跟着多出来 */
    @Test
    fun moduleCardsAreNotForOps() {
        val cards = AppGraph(CoreGraph.forTest(), AppConfig()).moduleCards
        assertTrue(cards.isNotEmpty())
        cards.forEach { assertNull(parse("""{"version":${OpsCard.VERSION},"id":"a","ui":${it.example},"data":{"sample":${CardSamples.DATA}}}""").card, it.def.name) }
    }

    /** 时间线每一项都要有内容 */
    @Test
    fun timelineItemsAreChecked() {
        val ui = """{"type":"Timeline","props":{"source":"${'$'}ref:rows","text":"${'$'}ref:item.t"}}"""
        assertNotNull(card(ui, """{"rows":[{"t":"a"}]}""").card)
        assertNull(card(ui, """{"rows":[{"t":"a"},{}]}""").card)
    }

    /** 两张权限表互不影响：助手的模型没有打开任意链接的能力 */
    @Test
    fun theModelCannotUseTheOpsTable() {
        val tools = AppGraph(CoreGraph.forTest(), AppConfig()).assistant.toToolRegistry()
        assertNull(tools[OpsCard.OPEN_LINK])
        // 示例卡片用到的组件运营也都能用，格式是同一套
        CardSamples.all.filter { "action" !in it.dsl }.forEach { s ->
            assertNotNull(parse("""{"version":1,"id":"a","ui":${s.dsl},"data":{"sample":${CardSamples.DATA}}}""").card, s.title)
        }
    }
}
