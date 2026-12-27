package com.carai.app.domain.api.mock

import com.carai.app.core.json.AppJson
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.domain.api.ok
import com.carai.app.domain.promotion.Promotion
import com.carai.app.domain.promotion.Promotions
import kotlinx.serialization.json.JsonObject

/** App 级接口：远程配置、运营内容（开屏 / 弹窗）、推送令牌登记、崩溃上报 */
internal fun MockHttpEngine.installApp() {
    route(HttpMethod.POST, "/client/crashes") { ok(true) }
    route(HttpMethod.GET, "/app/config") { ok(MOCK_CONFIG) }
    route(HttpMethod.GET, "/app/promotions") {
        ok(Promotions(
            splash = listOf(Promotion("splash_1", "https://picsum.photos/seed/splash1/1080/2340", "carai://booking?type=test_drive", mockText("预约试驾有礼", "Gifts for test drives"))),
            popups = listOf(Promotion("popup_1", "https://picsum.photos/seed/popup1/900/1200", "carai://product_detail?id=p1", mockText("充电装备专场", "Charging gear sale"), maxTimes = 3)),
        ))
    }
    route(HttpMethod.POST, "/push/bind") { ok(true) }
}

private val MOCK_CONFIG = AppJson.parseToJsonElement(
    """{"app_update":{"latest":"0.1.0","minSupported":"","notes":"1. 车况实时推送\n2. 折叠屏双栏布局\n3. 修复已知问题","url":"https://example.com/download"},"scan_enabled":true,"experiments":[{"id":"community_layout","variants":{"grid":100}},{"id":"service_floor","variants":{"on":100}}]}""",
) as JsonObject
