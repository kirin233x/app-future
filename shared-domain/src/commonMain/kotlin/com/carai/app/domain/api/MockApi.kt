package com.carai.app.domain.api

import com.carai.app.domain.common.PageDto
import com.carai.app.core.json.AppJson
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.net.MockRequest
import com.carai.app.core.time.AppClock
import com.carai.app.domain.api.mock.installApp
import com.carai.app.domain.api.mock.installAuth
import com.carai.app.domain.api.mock.installChargingHistory
import com.carai.app.domain.api.mock.installCommunity
import com.carai.app.domain.api.mock.installFeedback
import com.carai.app.domain.api.mock.MockReviews
import com.carai.app.domain.api.mock.installAddress
import com.carai.app.domain.api.mock.installBenefit
import com.carai.app.domain.api.mock.installCart
import com.carai.app.domain.api.mock.installMall
import com.carai.app.domain.api.mock.installReport
import com.carai.app.domain.api.mock.installOrder
import com.carai.app.domain.api.mock.installMessage
import com.carai.app.domain.api.mock.installScene
import com.carai.app.domain.api.mock.installSentry
import com.carai.app.domain.api.mock.installService
import com.carai.app.domain.api.mock.installShare
import com.carai.app.domain.api.mock.installSoftware
import com.carai.app.domain.api.mock.installTrip
import com.carai.app.domain.api.mock.installUpload
import com.carai.app.domain.api.mock.installVehicle
import com.carai.app.domain.api.mock.installVerify
import com.carai.app.domain.api.mock.installCarSale
import kotlinx.serialization.serializer

/**
 * 后端未就绪时的本地 Mock 接口（AppConfig.useMockApi = true 时生效）。
 * 按业务拆在 `api/mock/XxxMock.kt`，新业务加一个文件并在 [install] 里登记；业务代码无需改动。
 *
 * 一个 `group` 是一个业务，可以单独换成真接口（[ApiSources]）。名字写在配置里，改名会让别人的配置失效。
 */
object MockApi {
    const val MOCK_SMS_CODE = "123456"

    /** 登录这一组。别的业务用真接口时，要看它是不是也是真的 */
    const val AUTH = "auth"

    fun install(engine: MockHttpEngine, clock: AppClock): MockHttpEngine = engine.apply {
        group(AUTH) { installAuth() } // 登录、令牌、注销
        group("verify") { installVerify() } // 敏感操作验证
        val cars = group("vehicle") { installVehicle(clock) } // 车库、车况、控车、充电设置
        group("vehicle_share") { installShare(clock, cars.vehicles) } // 用车授权
        group("scene") { installScene(cars) } // 用车场景
        group("charging_history") { installChargingHistory(clock, cars) } // 充电记录
        group("trip") { installTrip(clock, cars) } // 行程
        group("software") { installSoftware(clock, cars) } // 车辆系统升级
        group("sentry") { installSentry(clock, cars) } // 哨兵记录
        group("community") { installCommunity(clock) } // 社区、作者、举报
        val reviews = MockReviews(clock)
        val products = group("mall") { installMall(reviews) } // 商品
        val coupons = group("benefit") { installBenefit(clock) } // 资料、积分、优惠券、勋章
        val orders = group("order") { installOrder(clock, products, coupons, reviews) } // 商城订单、评价
        group("cart") { installCart(products, orders) } // 购物车
        group("address") { installAddress() } // 收货地址
        group("driving_report") { installReport(clock) } // 行车报告
        group("service") { installService(clock) } // 服务首页、充电站、门店、预约
        group("message") { installMessage(clock) } // 消息、通知设置
        group("feedback") { installFeedback(clock) } // 意见反馈
        group("upload") { installUpload() } // 图片上传
        group("car_sale") { installCarSale() } // 选车、整车订单
        group("app") { installApp() } // 远程配置、活动、推送登记、崩溃上报
    }
}

// ---- 各 Mock 文件共用的小工具 ----

internal inline fun <reified T> ok(data: T): HttpResponse =
    MockHttpEngine.json(200, """{"code":0,"message":"ok","data":${AppJson.encodeToString(serializer<T>(), data)}}""")

internal fun fail(code: Int, message: String): HttpResponse = MockHttpEngine.json(200, """{"code":$code,"message":"$message"}""")

/** 需要登录的接口：没有 token 返回 401 */
internal inline fun MockRequest.authed(block: () -> HttpResponse): HttpResponse =
    if (header("Authorization") == null) MockHttpEngine.json(401, "{}") else block()

internal inline fun <reified T> MockRequest.body(): T = AppJson.decodeFromString(serializer<T>(), bodyText)

/** 内存列表按游标切页（游标 = 下一页起始下标） */
internal fun <T> List<T>.pageOf(req: MockRequest): PageDto<T> {
    val from = req.query("cursor")?.toIntOrNull() ?: 0
    val to = minOf(from + (req.query("size")?.toIntOrNull() ?: 20), size)
    return PageDto(if (from < to) subList(from, to) else emptyList(), if (to < size) to.toString() else null)
}
