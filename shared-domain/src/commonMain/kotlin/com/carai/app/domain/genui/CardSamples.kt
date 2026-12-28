package com.carai.app.domain.genui

import com.carai.app.domain.genui.binding.DataContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** 一张示例卡片 */
class CardSample(val title: String, val dsl: String)

/**
 * 卡片组件的示例，给「调试面板 → 卡片联调」用，也是写 DSL 时可以照抄的例子。
 * 新增组件必须在这里加一张，有单测检查。卡片里的数据统一从 `sample` 取。
 */
object CardSamples {
    const val DATA = """{"soc":78,"range":412,"range_max":600,"pressure":212,"note":"右后轮胎压偏低",
"days":[{"label":"周一","km":32.5},{"label":"周二","km":18},{"label":"周三","km":46.2},{"label":"周四","km":0},{"label":"周五","km":61.8}],
"trips":[{"name":"里程","now":"128.5 km","before":"140 km"},{"name":"电耗","now":"13.9 度","before":"14.6 度"}],
"steps":[{"text":"发起","time":"08:42","state":"done"},{"text":"已受理","time":"08:42","state":"current"},{"text":"等待结果","time":"","state":"pending"}],
"tires":[{"position":"左前","kpa":250,"level":"normal"},{"position":"右前","kpa":250,"level":"normal"},{"position":"左后","kpa":248,"level":"normal"},{"position":"右后","kpa":212,"level":"warning"}],
"stations":[{"name":"科技园超充站","distance":"1.2 km","free":"空闲 6 个","level":"normal"},{"name":"海岸城充电站","distance":"3.4 km","free":"已满","level":"danger"}]}"""

    /** 一条混排的回答，格式见 `AnswerProtocol`，给「调试面板 → 回答联调」用 */
    const val ANSWER = """{"version":1,"blocks":[
{"id":"a","type":"markdown","text":"**这周的用车情况**\n\n电量还有 {{sample.soc}}%，大约能开 {{sample.range}} 公里。"},
{"id":"b","type":"card","node":{"type":"Chart","props":{"title":"每天里程","source":"${'$'}ref:sample.days","label":"${'$'}ref:item.label","value":"${'$'}ref:item.km","unit":" km"}}},
{"id":"c","type":"markdown","text":"- 周五开得最多\n- {{sample.note}}，出发前先看一下"},
{"id":"d","type":"card","node":{"type":"Column","children":[
  {"type":"Metric","props":{"label":"剩余续航","value":"${'$'}ref:sample.range","unit":"km","note":"{{sample.note}}"}},
  {"type":"Table","props":{"title":"和上周比","a":"这周","b":"上周","source":"${'$'}ref:sample.trips"},"children":[{"type":"TableRow","props":{"label":"{{item.name}}","a":"{{item.now}}","b":"{{item.before}}"}}]}]}},
{"id":"e","type":"card","node":{"type":"Timeline","props":{"title":"这次操作","source":"${'$'}ref:sample.steps","text":"${'$'}ref:item.text","time":"${'$'}ref:item.time","state":"${'$'}ref:item.state"}}},
{"id":"f","type":"card","node":{"type":"ActionGroup","children":[
  {"type":"Button","props":{"label":"附近的充电站"},"action":{"tool":"charging_search","args":{}}},
  {"type":"Button","props":{"label":"查物流","style":"secondary"},"action":{"tool":"order_shipping","args":{}}}]}}]}"""

    /** 按 [json] 准备渲染数据；不是合法的 JSON 对象时返回 null */
    fun data(json: String = DATA): DataContext? =
        runCatching { Json.parseToJsonElement(json).jsonObject }.getOrNull()?.let { root: JsonObject -> DataContext().with("sample", root) }

    val all = listOf(
        CardSample(
            "文字和标签",
            """{"type":"Column","children":[
  {"type":"Text","props":{"text":"车辆状态","style":"title"}},
  {"type":"Text","props":{"text":"剩余续航 {{sample.range}} km"}},
  {"type":"StatusBadge","props":{"level":"warning","text":"${'$'}ref:sample.note"}}]}""",
        ),
        CardSample(
            "指标",
            """{"type":"Column","children":[
  {"type":"Row","children":[
    {"type":"Gauge","props":{"label":"电量","value":"${'$'}ref:sample.soc","unit":"%","variant":"ring"}},
    {"type":"Gauge","props":{"label":"右后胎压","value":"${'$'}ref:sample.pressure","unit":"kPa","level":"warning"}}]},
  {"type":"Gauge","props":{"label":"续航","value":"${'$'}ref:sample.range","max":"${'$'}ref:sample.range_max","unit":"km"}}]}""",
        ),
        CardSample(
            "大数字",
            """{"type":"Metric","props":{"label":"剩余续航","value":"${'$'}ref:sample.range","unit":"km","note":"{{sample.note}}"}}""",
        ),
        CardSample(
            "对比表",
            """{"type":"Column","children":[
  {"type":"Table","props":{"title":"和上周比","a":"这周","b":"上周"},"children":[
    {"type":"TableRow","props":{"label":"周一里程","a":"{{sample.days[0].km}} km","b":"{{sample.days[1].km}} km"}}]},
  {"type":"Table","props":{"a":"这周","b":"上周","source":"${'$'}ref:sample.trips"},"children":[
    {"type":"TableRow","props":{"label":"{{item.name}}","a":"{{item.now}}","b":"{{item.before}}"}}]}]}""",
        ),
        CardSample(
            "时间线",
            """{"type":"Timeline","props":{"title":"这次操作","source":"${'$'}ref:sample.steps","text":"${'$'}ref:item.text","time":"${'$'}ref:item.time","state":"${'$'}ref:item.state"}}""",
        ),
        CardSample(
            "一排按钮",
            """{"type":"ActionGroup","children":[
  {"type":"Button","props":{"label":"找充电站"},"action":{"tool":"charging_search","args":{}}},
  {"type":"Button","props":{"label":"查物流","style":"secondary"},"action":{"tool":"order_shipping","args":{}}}]}""",
        ),
        CardSample(
            "柱状图",
            """{"type":"Chart","props":{"title":"每天里程","source":"${'$'}ref:sample.days","label":"${'$'}ref:item.label","value":"${'$'}ref:item.km","unit":" km"}}""",
        ),
        CardSample(
            "折线图",
            """{"type":"Chart","props":{"title":"每天里程","source":"${'$'}ref:sample.days","label":"${'$'}ref:item.label","value":"${'$'}ref:item.km","unit":" km","variant":"line"}}""",
        ),
        CardSample(
            "列表和按钮",
            """{"type":"Column","children":[
  {"type":"List","props":{"title":"附近的充电站","source":"${'$'}ref:sample.stations"},"children":[
    {"type":"ListItem","props":{"title":"${'$'}ref:item.name","subtitle":"${'$'}ref:item.distance","trailing":"${'$'}ref:item.free","level":"${'$'}ref:item.level"}}]},
  {"type":"Button","props":{"label":"查看更多"},"action":{"tool":"charging_search","args":{}}}]}""",
        ),
    )
}
