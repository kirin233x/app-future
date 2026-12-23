package com.carai.app.domain.api.mock

import com.carai.app.core.json.AppJson
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.domain.api.ok
import kotlinx.serialization.json.JsonObject

/** App 级接口：远程配置、推送令牌登记、崩溃上报 */
internal fun MockHttpEngine.installApp() {
    route(HttpMethod.POST, "/client/crashes") { ok(true) }
    route(HttpMethod.GET, "/app/config") { ok(MOCK_CONFIG) }
    route(HttpMethod.POST, "/push/bind") { ok(true) }
}

private val MOCK_CONFIG = AppJson.parseToJsonElement(
    """{"app_update":{"latest":"0.1.0","minSupported":"","notes":"1. 车况实时推送\n2. 折叠屏双栏布局\n3. 修复已知问题","url":"https://example.com/download"},"scan_enabled":true}""",
) as JsonObject
