package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.time.AppClock
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.body
import com.carai.app.domain.api.ok
import com.carai.app.domain.api.pageOf
import com.carai.app.domain.message.AppMessage
import com.carai.app.domain.message.MarkReadRequest
import com.carai.app.domain.message.MessageSender
import com.carai.app.domain.message.MessageType
import com.carai.app.domain.message.NotificationPrefs

/** 消息中心与通知偏好，已读和删除保存在内存 */
internal fun MockHttpEngine.installMessage(clock: AppClock) {
    val wang = MessageSender("u1", "老王爱露营")
    val lin = MessageSender("u2", "小林的蓝车")
    val seeds = listOf(
        AppMessage("", MessageType.VEHICLE_ALERT.id, "右后轮胎压偏低", "当前 212 kPa，建议尽快补气或到店检查。", link = "carai://vehicle_control"),
        AppMessage("", MessageType.COMMENT.id, "老王爱露营 评论了你", "这个营地在哪？求定位！", wang, "carai://post_detail?id=recommend-0"),
        AppMessage("", MessageType.VEHICLE_REMINDER.id, "充电完成", "电量已到 90%，可以拔枪了。", link = "carai://home?tab=car"),
        AppMessage("", MessageType.LIKE.id, "小林的蓝车 赞了你的帖子", "周末自驾去山里露营，一箱电来回完全够用。", lin, "carai://post_detail?id=recommend-0"),
        AppMessage("", MessageType.BOOKING.id, "保养预约已确认", "周六上午 10:00，深圳南山体验中心，请提前 10 分钟到店。", link = "carai://booking?type=maintenance"),
        AppMessage("", MessageType.FOLLOW.id, "老王爱露营 关注了你", "去看看 TA 的主页", wang),
        AppMessage("", MessageType.MARKETING.id, "周末充电半价", "本周六日，指定超充站服务费五折。", link = "carai://charging_stations"),
        AppMessage("", MessageType.SYSTEM.id, "新设备登录提醒", "你的账号在一台新设备上登录。如果不是你本人操作，请尽快修改密码。"),
        AppMessage("", MessageType.ORDER.id, "你的反馈有回复了", "感谢反馈，充电地图加载慢的问题会在下个版本修复。", link = "carai://feedback_history"),
        AppMessage("", MessageType.VEHICLE_ALERT.id, "哨兵：有人长时间停留", "车辆周围有异常，已保存录像。", link = "carai://sentry_event?id=se0"),
        AppMessage("", MessageType.VEHICLE_REMINDER.id, "车辆系统有新版本", "3.2.0 可以下载了。", link = "carai://software_update"),
    )
    val list = MutableList(27) { i -> seeds[i % seeds.size].copy(id = "m$i", createdAtMillis = clock.nowMillis() - i * 97 * 60_000L, read = i >= 6) }
    var prefs = NotificationPrefs()

    route(HttpMethod.GET, "/messages/unread") { req -> req.authed { ok(list.filter { !it.read && prefs.accepts(it) }.groupingBy { it.type }.eachCount()) } }
    route(HttpMethod.GET, "/messages") { req ->
        req.authed { ok(list.filter(prefs::accepts).filter { m -> req.query("category").let { it.isNullOrEmpty() || m.kind.category.id == it } }.pageOf(req)) }
    }
    route(HttpMethod.POST, "/messages/read") { req ->
        req.authed {
            val r = req.body<MarkReadRequest>()
            list.indices.filter { i -> if (r.ids.isNotEmpty()) list[i].id in r.ids else r.category == null || list[i].kind.category.id == r.category }
                .forEach { list[it] = list[it].copy(read = true) }
            ok(true)
        }
    }
    route(HttpMethod.DELETE, "/messages/{id}") { req -> req.authed { ok(list.removeAll { it.id == req.path("id") }) } }
    route(HttpMethod.GET, "/notification/prefs") { req -> req.authed { ok(prefs) } }
    route(HttpMethod.PUT, "/notification/prefs") { req -> req.authed { prefs = req.body(); ok(true) } }
}
