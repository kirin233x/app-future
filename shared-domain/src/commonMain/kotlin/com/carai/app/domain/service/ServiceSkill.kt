package com.carai.app.domain.service

import com.carai.app.core.location.LocationOptions
import com.carai.app.core.location.LocationService
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.core.platform.SystemService
import com.carai.app.core.util.Formats
import com.carai.app.core.location.Geo
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.router.LoginRequired
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** 助手的服务功能：充电站、预约、客服 */
class ServiceSkill(private val repo: ServiceRepository, private val location: LocationService, private val system: SystemService) : AssistantSkill {
    override val id = "service"
    override val group = SkillGroup.SERVICE

    override val functions = listOf(
        AssistantFunction(
            name = "charging_search", title = "找充电站", risk = FunctionRisk.QUERY,
            description = "查找附近的充电站，返回名称、距离、空闲桩数和每度电价格",
            examples = listOf("附近有充电站吗", "找充电站"),
        ) { charging() },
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
            ?.let { AssistantReply.Text("最近一次${it.type.title}：${it.date}，${it.storeName}，${it.status}", listOf("打开我的预约")) }
            ?: AssistantReply.Text("你还没有预约", listOf("预约保养", "预约试驾"))
    }

    private suspend fun charging(): AssistantReply {
        // 对话里不能干等，室内没信号时尽快退回默认位置
        val located = location.lastLocation?.let { AppResult.Success(it) } ?: location.current(LocationOptions(timeoutMs = LOCATE_TIMEOUT_MS))
        val here = located.getOrNull()
        val lat = here?.latitude ?: DEFAULT_LAT
        val lng = here?.longitude ?: DEFAULT_LNG
        val list = when (val r = repo.chargingStations(lat, lng)) {
            is AppResult.Failure -> return AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> r.value.map { it to Geo.distanceMeters(lat, lng, it.latitude, it.longitude) }.sortedBy { it.second }.take(MAX_STATIONS)
        }
        if (list.isEmpty()) return AssistantReply.Text("附近没有找到充电站")
        val data = buildJsonObject {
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
            is AppResult.Success -> "附近有 ${list.size} 个充电站，离你最近的排在前面"
            is AppResult.Failure -> "${located.error.userMessage}。先列出默认位置附近的 ${list.size} 个充电站，距离仅供参考"
        }
        return AssistantReply.Card(text, "charging_search", data, CARD)
    }

    private companion object {
        const val MAX_STATIONS = 4
        const val LOCATE_TIMEOUT_MS = 5_000L
        const val DEFAULT_LAT = 22.5405
        const val DEFAULT_LNG = 113.9345
        val CARD = """
            {"type":"Column","children":[
              {"type":"List","props":{"source":"${'$'}ref:charging_search.stations"},"children":[
                {"type":"ListItem","props":{"title":"{{item.name}}","subtitle":"{{item.distance}} · {{item.speed}} · {{item.price}}","trailing":"空闲 {{item.free}}/{{item.total}}","level":"${'$'}ref:item.level"}}]},
              {"type":"Button","props":{"label":"查看全部并导航","style":"secondary"},"action":{"tool":"open_page","args":{"page":"充电站"}}}
            ]}
        """.trimIndent()
    }
}
