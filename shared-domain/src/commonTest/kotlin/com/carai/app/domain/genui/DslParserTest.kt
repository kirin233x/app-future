package com.carai.app.domain.genui

import com.carai.app.domain.genui.agent.OfflineSamples
import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.genui.binding.DataContext
import com.carai.app.domain.genui.dsl.DslParser
import com.carai.app.domain.genui.dsl.LiteralDigitPolicy
import com.carai.app.domain.genui.dsl.ParserConfig
import com.carai.app.domain.genui.dsl.PropValue
import com.carai.app.domain.genui.dsl.UiNode
import com.carai.app.domain.genui.tools.MockVehicleBackend
import com.carai.app.domain.genui.tools.VehicleScenario
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DslParserTest {
    private val parser = DslParser()
    private val backend = MockVehicleBackend(VehicleScenario.NORMAL)
    private val ctx = DataContext()
        .with("vehicle", backend.vehicleStatus())
        .with("charging", backend.chargingStations())

    private fun types(root: UiNode?): List<String> {
        val out = mutableListOf<String>()
        root?.walk { out += it.type }
        return out
    }

    // ---------- 图表 ----------

    @Test
    fun chartOnlyShowsBoundData() {
        val data = DataContext().with("r", Json.parseToJsonElement("""{"days":[{"d":"周一","km":12.5},{"d":"周二"},{"d":"周三","km":0}]}"""))
        fun chart(props: String) = parser.parse("""{"type":"Chart","props":{$props}}""").root
        val c = assertNotNull(chart(""""source":"${'$'}ref:r.days","label":"${'$'}ref:item.d","value":"${'$'}ref:item.km","variant":"pie""""))
        assertEquals("bar", c.enumProp("variant"), "不认识的样式用柱状图")
        assertEquals(
            listOf("周一" to 12.5, "周二" to null, "周三" to 0.0),
            Binder.points(c.props["source"], c.props["label"], c.props["value"], data),
        )
        assertEquals(emptyList(), Binder.points(c.props["source"], c.props["label"], c.props["value"], DataContext()), "没有数据不崩溃")
        assertNull(chart(""""source":"${'$'}ref:r.days","label":"${'$'}ref:item.d","value":35"""), "模型自己写的数值不画")
    }

    @Test
    fun tableAndActionsNeedChildren() {
        fun parse(dsl: String) = parser.parse(dsl).root
        val row = """{"type":"TableRow","props":{"label":"里程","a":"{{r.km}} km"}}"""
        val table = assertNotNull(parse("""{"type":"Table","props":{"a":"这周"},"children":[$row,{"type":"Text","props":{"text":"x"}}]}"""))
        assertEquals(listOf("TableRow"), table.children.map { it.type }, "只留下表格的行")
        assertEquals(1, assertNotNull(parse("""{"type":"Table","props":{"a":"这周","source":"${'$'}ref:r.rows"},"children":[$row,$row]}""")).children.size, "绑定数组时只留一个模板")
        assertNull(parse("""{"type":"Table","props":{"a":"这周"},"children":[]}"""), "空表格不显示")
        assertNull(parse("""{"type":"Table","children":[$row]}"""), "没有表头不显示")
        assertNull(parse("""{"type":"ActionGroup","children":[{"type":"Button","props":{"label":"没有动作"}}]}"""), "按钮都不能用就整组不显示")
        assertNull(parse("""{"type":"Metric","props":{"label":"里程","value":128}}"""), "模型自己写的数字不要")
        assertNull(parse("""{"type":"Timeline","props":{"source":"${'$'}ref:r.rows","text":"写死的"}}"""), "时间线的内容要来自数据")
        val metric = assertNotNull(parse("""{"type":"Metric","props":{"label":"里程","value":"${'$'}ref:r.none"}}"""))
        assertNull(Binder.number(metric.props["value"], DataContext()), "没有数据不能变成 0")
    }

    @Test
    fun longTextIsCut() {
        val r = parser.parse("""{"type":"Text","props":{"text":"${"长".repeat(1995)}{{r.name}}后面"}}""")
        assertTrue(r.issues.any { "截断" in it.message })
        assertEquals(1995, assertIs<PropValue.Str>(r.root!!.props["text"]).value.length, "不能留下写到一半的引用")
    }

    // ---------- 正常 DSL ----------

    @Test
    fun parsesSpecExample() {
        val dsl = """
        {
          "type": "Column",
          "children": [
            { "type": "StatusBadge", "props": { "level": "warning", "text": "左后轮胎压偏低" } },
            { "type": "Gauge", "props": { "label": "电量", "value": "${'$'}ref:vehicle.battery_pct", "unit": "%" } },
            { "type": "Button", "props": { "label": "查附近充电站" },
              "action": { "tool": "search_charging_stations" } }
          ]
        }
        """
        val r = parser.parse(dsl)
        assertNotNull(r.root)
        assertEquals(listOf("Column", "StatusBadge", "Gauge", "Button"), types(r.root))
        assertTrue(r.issues.isEmpty(), "不应有问题：${r.issues}")
        val gauge = r.root!!.children[1]
        assertEquals(76.0, Binder.number(gauge.props["value"], ctx))
        assertEquals("search_charging_stations", r.root!!.children[2].action?.tool)
    }

    @Test
    fun allOfflineSamplesParseCleanly() {
        val samples = listOf(
            OfflineSamples.STATUS_NORMAL, OfflineSamples.STATUS_LOW_BATTERY, OfflineSamples.STATUS_TIRE_LOW,
            OfflineSamples.CHARGING, OfflineSamples.control("open_trunk", "打开后备箱", "注意安全"),
        )
        samples.forEach { dsl ->
            val r = parser.parse(dsl)
            assertNotNull(r.root, dsl)
            assertTrue(r.issues.isEmpty(), "样例不应有问题：${r.issues}\n$dsl")
        }
    }

    @Test
    fun templateTextResolvesFromData() {
        val r = parser.parse("""{"type":"Text","props":{"text":"续航 {{vehicle.range_km}} km"}}""")
        assertEquals("续航 412 km", Binder.text(r.root!!.props["text"], ctx))
    }

    @Test
    fun listSourceTemplate() {
        val r = parser.parse(OfflineSamples.CHARGING)
        val list = r.root!!.children.first { it.type == "List" }
        val items = Binder.array(list.props["source"], ctx)
        assertEquals(4, items?.size)
        val tpl = list.children.single()
        val first = ctx.withItem(items!![0])
        assertEquals("空闲 3/8", Binder.text(tpl.props["trailing"], first))
        assertEquals("快充 · 1.2 km · 1.35 元/度", Binder.text(tpl.props["subtitle"], first))
    }

    @Test
    fun acceptsCodeFenceAndRootArray() {
        val r = parser.parse("```json\n[{\"type\":\"Text\",\"props\":{\"text\":\"你好\"}}]\n```")
        assertEquals(listOf("Column", "Text"), types(r.root))
    }

    // ---------- 未知组件 ----------

    @Test
    fun unknownLeafComponentIsDropped() {
        val r = parser.parse("""{"type":"Column","children":[{"type":"Map","props":{"lat":1}},{"type":"Text","props":{"text":"ok"}}]}""")
        assertEquals(listOf("Column", "Text"), types(r.root))
        assertTrue(r.issues.any { "未注册组件" in it.message })
    }

    @Test
    fun unknownContainerDegradesToColumnKeepingChildren() {
        val r = parser.parse("""{"type":"FancyCard","children":[{"type":"Text","props":{"text":"保留"}}]}""")
        assertEquals(listOf("Column", "Text"), types(r.root))
    }

    @Test
    fun unknownRootWithoutChildrenGivesNullRoot() {
        val r = parser.parse("""{"type":"WebView","props":{"url":"x"}}""")
        assertNull(r.root)
        assertTrue(r.issues.isNotEmpty())
    }

    // ---------- 非法属性 ----------

    @Test
    fun unknownPropIsDropped() {
        val r = parser.parse("""{"type":"Text","props":{"text":"hi","color":"#f00","onClick":"alert(1)"}}""")
        assertEquals(setOf("text", "style"), r.root!!.props.keys)
    }

    @Test
    fun invalidEnumFallsBackToDefault() {
        val r = parser.parse("""{"type":"StatusBadge","props":{"level":"critical","text":"注意"}}""")
        assertEquals(PropValue.Str("normal"), r.root!!.props["level"])
    }

    @Test
    fun literalNumberForBoundPropIsRejected() {
        // value 必填且只能是 $ref，模型直接写 88 → 属性丢弃 → 必填缺失 → 节点丢弃
        val r = parser.parse("""{"type":"Column","children":[{"type":"Gauge","props":{"label":"电量","value":88}}]}""")
        assertEquals(listOf("Column"), types(r.root))
        assertTrue(r.issues.any { "\$ref" in it.message })
    }

    @Test
    fun literalDigitsInTextAreMasked() {
        val r = parser.parse("""{"type":"Text","props":{"text":"电量 76%"}}""")
        assertEquals("电量 **%", Binder.text(r.root!!.props["text"], ctx))
        val warnOnly = DslParser(config = ParserConfig(literalDigits = LiteralDigitPolicy.WARN))
            .parse("""{"type":"Text","props":{"text":"电量 76%"}}""")
        assertEquals("电量 76%", Binder.text(warnOnly.root!!.props["text"], ctx))
        assertTrue(warnOnly.issues.isNotEmpty())
    }

    @Test
    fun wrongTypesDoNotCrash() {
        val r = parser.parse(
            """{"type":"Column","props":"oops","children":[
                 {"type":"Text","props":{"text":{"nested":true},"style":42}},
                 {"type":"Text","props":{"text":12345}},
                 {"type":"Row","children":"not-an-array"},
                 {"type":123},
                 "string-node",
                 null
               ]}"""
        )
        assertNotNull(r.root)
        // 第一个 Text 的 text 类型错误 → 必填缺失丢弃；第二个数字被当作文本并遮蔽
        assertEquals(listOf("Column", "Text", "Row"), types(r.root))
        assertEquals("*****", Binder.text(r.root!!.children[0].props["text"], ctx))
    }

    @Test
    fun buttonWithoutValidActionIsDropped() {
        val r = parser.parse(
            """{"type":"Column","children":[
                 {"type":"Button","props":{"label":"无动作"}},
                 {"type":"Button","props":{"label":"未注册"},"action":{"tool":"rm_rf"}},
                 {"type":"Button","props":{"label":"非法参数"},"action":{"tool":"vehicle_control","args":{"command":"self_destruct"}}},
                 {"type":"Button","props":{"label":"合法"},"action":{"tool":"vehicle_control","args":{"command":"open_trunk","extra":"x"}}}
               ]}"""
        )
        assertEquals(1, r.root!!.children.size)
        val ok = r.root!!.children.single()
        assertEquals("open_trunk", ok.action!!.args["command"].toString().trim('"'))
        assertEquals(setOf("command"), ok.action!!.args.keys)
    }

    @Test
    fun leafChildrenIgnoredAndListOnlyAcceptsListItem() {
        val r = parser.parse(
            """{"type":"Column","children":[
                 {"type":"Text","props":{"text":"a"},"children":[{"type":"Text","props":{"text":"b"}}]},
                 {"type":"List","children":[{"type":"Text","props":{"text":"x"}},{"type":"ListItem","props":{"title":"y"}}]}
               ]}"""
        )
        assertEquals(listOf("Column", "Text", "List", "ListItem"), types(r.root))
    }

    @Test
    fun brokenOfflineSampleStillRenders() {
        val r = parser.parse(OfflineSamples.BROKEN)
        assertNotNull(r.root)
        assertTrue(r.issues.size >= 8, "应该记录多条问题：${r.issues}")
        assertTrue("Carousel" !in types(r.root))
    }

    // ---------- 非法 JSON ----------

    @Test
    fun notJsonOrTruncatedJsonDoesNotCrash() {
        assertNull(parser.parse(OfflineSamples.NOT_JSON).root)
        assertNull(parser.parse("""{"type":"Column","children":[{"type":"Text""").root)
        assertNull(parser.parse("").root)
        assertNull(parser.parse("null").root)
    }

    @Test
    fun deepNestingIsCut() {
        var dsl = """{"type":"Text","props":{"text":"leaf"}}"""
        repeat(50) { dsl = """{"type":"Column","children":[$dsl]}""" }
        val r = parser.parse(dsl)
        assertNotNull(r.root)
        assertTrue(r.issues.any { "嵌套" in it.message })
    }

    // ---------- 引用不存在的数据 ----------

    @Test
    fun missingRefRendersPlaceholder() {
        val r = parser.parse(
            """{"type":"Column","children":[
                 {"type":"Gauge","props":{"label":"油量","value":"${'$'}ref:vehicle.fuel_level","unit":"L"}},
                 {"type":"Text","props":{"text":"{{charging.stations[99].name}} / {{nope.x}}"}},
                 {"type":"StatusBadge","props":{"level":"warning","text":"${'$'}ref:vehicle.alerts[0].text"}}
               ]}"""
        )
        val (gauge, text, badge) = r.root!!.children
        assertNull(Binder.number(gauge.props["value"], ctx))
        assertEquals("-- / --", Binder.text(text.props["text"], ctx))
        // 正常数据下 alerts 为空数组
        assertEquals(Binder.MISSING, Binder.text(badge.props["text"], ctx))
        // 空上下文同样不崩溃
        assertEquals(Binder.MISSING, Binder.text(badge.props["text"], DataContext()))
    }

    @Test
    fun invalidRefPathIsRejectedAtParseTime() {
        val r = parser.parse("""{"type":"Text","props":{"text":"${'$'}ref:vehicle..battery[x]"}}""")
        assertNull(r.root)
    }

    @Test
    fun refToNonNumberGivesNull() {
        val r = parser.parse("""{"type":"Gauge","props":{"label":"x","value":"${'$'}ref:vehicle.summary"}}""")
        assertNull(Binder.number(r.root!!.props["value"], ctx))
        assertIs<PropValue.Ref>(r.root!!.props["value"])
    }
}
