package com.carai.app.domain.service

import com.carai.app.core.i18n.i18nZh
import com.carai.app.core.platform.SystemService
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.core.util.Formats
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionParam
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.QueryOutput
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.assistant.number
import com.carai.app.domain.assistant.text
import com.carai.app.domain.router.LoginRequired
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** 助手的服务功能：充电站、预约、客服 */
class ServiceSkill(private val repo: ServiceRepository, private val places: PlaceService, private val system: SystemService) : AssistantSkill {
    override val id = "service"
    override val group = SkillGroup.SERVICE

    override val functions = listOf(
        AssistantFunction(
            name = "charging_search", title = "找充电站", risk = FunctionRisk.QUERY,
            description = "查找用户当前位置附近的充电站，返回名称、距离、空闲桩数和每度电价格。不能按别的地点找",
            examples = listOf("附近有充电站吗", "找充电站"),
            // 「充电站」也是页面名，问在哪直接列出来，比打开页面快
            sayings = listOf("充电站", "充电桩").flatMap { s -> listOf("在哪", "在哪里", "在哪儿").map { s + it } }.associateWith { emptyMap() },
            params = listOf(
                FunctionParam("wish", "筛选条件，多个用逗号隔开：fast 只要快充 / free 只要有空闲桩 / cheapest 价格低的在前；没说就不填", find = StationWish::find),
                FunctionParam("place", "用户说的不是当前位置的地点，如「公司」「家」；没说就不填", find = { PLACE.find(it)?.value }),
            ),
            output = QueryOutput(
                "离现在的位置最近的几个，查询的时刻", "充电站", validMinutes = 5,
                fields = arrayOf(text("stations[].name", "名称"), text("stations[].distance", "距离"), text("stations[].price", "每度电价格"), number("stations[].free", "空闲桩", "个"), number("stations[].total", "全部桩", "个"), text("stations[].speed", "快充或慢充"), text("stations[].level", "状态色"), text(QueryOutput.NOTE, "位置和条件的说明")),
            ),
        ) { charging(StationWish.parse(it.arg("wish")), elsewhere = it.arg("place") != null) },
        AssistantFunction(
            name = "booking_maintenance", title = "预约保养维修", risk = FunctionRisk.LOW,
            description = "打开保养、维修、检修的预约页面，由用户自己选门店和时间",
            examples = listOf("预约保养"), requires = setOf(LoginRequired),
        ) { AssistantReply.Open("booking", "好的，选一下门店和时间", mapOf("type" to BookingType.MAINTENANCE.id)) },
        AssistantFunction(
            name = "booking_test_drive", title = "预约试驾", risk = FunctionRisk.LOW,
            description = "打开试驾预约页面，由用户自己选门店和时间",
            examples = listOf("预约试驾"), requires = setOf(LoginRequired),
        ) { AssistantReply.Open("booking", "好的，选一下门店和时间", mapOf("type" to BookingType.TEST_DRIVE.id)) },
        AssistantFunction(
            name = "booking_query", title = "查我的预约", risk = FunctionRisk.QUERY,
            description = "查询保养、试驾预约的日期、门店和进度",
            examples = listOf("我的预约是哪天", "查预约"), requires = setOf(LoginRequired),
        ) { latestBooking() },
        AssistantFunction(
            name = "contact_service", title = "联系客服", risk = FunctionRisk.LOW,
            description = "拨打客服热线，也用于道路救援、事故求助",
            examples = listOf("联系客服", "道路救援"),
        ) {
            val phone = repo.home().getOrNull()?.hotline?.ifEmpty { null }
            if (phone == null) AssistantReply.Failed("暂时查不到客服电话，请稍后再试") else {
                system.dial(phone)
                AssistantReply.Text("已打开拨号界面：$phone。如果有人受伤，请先拨打 120 和 122。")
            }
        },
    )

    private suspend fun latestBooking(): AssistantReply = when (val r = repo.bookings(null, 1)) {
        is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
        is AppResult.Success -> r.value.items.firstOrNull()
            ?.let { AssistantReply.Text("最近一次${i18nZh(it.type.textId)}：${it.date}，${it.storeName}，${it.status}", listOf("打开我的预约")) }
            ?: AssistantReply.Text("你还没有预约", listOf("预约保养", "预约试驾"))
    }

    private suspend fun charging(filter: StationFilter, elsewhere: Boolean): AssistantReply {
        // 对话里不能干等，室内没信号时尽快退回默认位置
        val located = places.recent()?.let { AppResult.Success(it) } ?: places.locate(LOCATE_TIMEOUT_MS)
        val (lat, lng) = (located.getOrNull() ?: places.default).gcj02
        val all = when (val r = repo.chargingStations(lat, lng)) {
            is AppResult.Failure -> return AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> r.value
        }
        if (all.isEmpty()) return noted("附近没有找到充电站")
        val matched = filter.apply(all, lat, lng)
        val kind = (if (filter.freeOnly) "有空闲桩的" else "") + if (filter.fastOnly) "快充站" else "充电站"
        if (matched.isEmpty()) return noted("附近没有$kind，要看看全部充电站吗？", listOf("附近有充电站吗"))
        val list = matched.take(MAX_STATIONS)
        val data = buildJsonObject {
            if (located is AppResult.Failure) put(QueryOutput.NOTE, "没有取到现在的位置，这是默认位置附近的，距离仅供参考")
            else if (elsewhere) put(QueryOutput.NOTE, "只能按现在的位置找，不是用户说的地点附近")
            putJsonArray("stations") {
                list.forEach { (s, distance) ->
                    addJsonObject {
                        put("name", s.name)
                        put("distance", Formats.distance(distance))
                        put("price", "${Formats.price(s.centsPerKwh)}/度")
                        put("free", s.freePiles)
                        put("total", s.totalPiles)
                        put("speed", if (s.fast) "快充" else "慢充")
                        put("level", if (s.freePiles > 0) "normal" else "warning")
                    }
                }
            }
        }
        val text = when (located) {
            is AppResult.Success -> (if (elsewhere) "目前只能按你现在的位置找。" else "") + "附近有 ${matched.size} 个$kind，${if (filter.cheapest) "价格低的" else "离你最近的"}排在前面"
            is AppResult.Failure -> "${located.error.userMessage}。先列出默认位置附近的 ${matched.size} 个$kind，距离仅供参考"
        }
        return AssistantReply.Card(text, "charging_search", data, card(filter))
    }

    private fun noted(text: String, suggestions: List<String> = emptyList()) = AssistantReply.Text(text, suggestions, data = buildJsonObject { put(QueryOutput.NOTE, text) })

    private companion object {
        val PLACE = Regex("公司|单位|家附近|我家|高速")
        const val MAX_STATIONS = 4
        const val LOCATE_TIMEOUT_MS = 5_000L
        /** 按钮把条件带到列表页，不用重新选 */
        fun card(filter: StationFilter) = """
            {"type":"Column","children":[
              {"type":"List","props":{"source":"${'$'}ref:charging_search.stations"},"children":[
                {"type":"ListItem","props":{"title":"{{item.name}}","subtitle":"{{item.distance}} · {{item.speed}} · {{item.price}}","trailing":"空闲 {{item.free}}/{{item.total}}","level":"${'$'}ref:item.level"}}]},
              {"type":"Button","props":{"label":"查看全部并导航","style":"secondary"},"action":{"tool":"open_page","args":{"page":"充电站","filter":"${StationWish.idsOf(filter)}"}}}
            ]}
        """.trimIndent()
    }
}
