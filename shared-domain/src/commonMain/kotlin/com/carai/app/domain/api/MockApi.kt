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
import com.carai.app.domain.api.mock.installVehicle
import com.carai.app.domain.api.mock.installVerify
import com.carai.app.domain.api.mock.installCarSale
import kotlinx.serialization.serializer

/**
 * 后端未就绪时的本地 Mock 接口（AppConfig.useMockApi = true 时生效）。
 * 按业务拆在 `api/mock/XxxMock.kt`，新业务加一个文件并在 [install] 里登记；业务代码无需改动，后端就绪后把 useMockApi 关掉。
 */
object MockApi {
    const val MOCK_SMS_CODE = "123456"

    fun install(engine: MockHttpEngine, clock: AppClock): MockHttpEngine = engine.apply {
        installAuth()
        installVerify()
        val cars = installVehicle(clock)
        installShare(clock, cars.vehicles)
        installScene(cars)
        installChargingHistory(clock, cars)
        installTrip(clock, cars)
        installSoftware(clock, cars)
        installSentry(clock, cars)
        installCommunity(clock)
        val reviews = MockReviews(clock)
        val products = installMall(reviews)
        installCart(products, installOrder(clock, products, installBenefit(clock), reviews))
        installAddress()
        installReport(clock)
        installService(clock)
        installMessage(clock)
        installFeedback(clock)
        installCarSale()
        installApp()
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
