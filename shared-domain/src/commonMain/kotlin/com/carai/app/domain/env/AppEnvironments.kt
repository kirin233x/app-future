package com.carai.app.domain.env

import com.carai.app.core.env.AppEnvironment
import com.carai.app.core.env.EnvIds

/**
 * 本 App 的环境列表：现网 / 镜像 / 预发布。地址按实际后端修改即可。
 * - 正式包（AppConfig.debug=false）固定现网、不可切换
 * - 调试包可在「我的 → 调试面板」切换，重启后保持
 * - 宿主传入的 apiBaseUrl（local.properties `app.apiBaseUrl`）覆盖现网地址
 */
object AppEnvironments {
    fun all(prodApiOverride: String? = null): List<AppEnvironment> = listOf(
        AppEnvironment(
            id = EnvIds.PROD, name = "现网",
            apiBaseUrl = prodApiOverride?.takeIf { it.isNotBlank() } ?: "https://api.example.com/v1",
            h5BaseUrl = "https://m.example.com",
            trackerUrl = "https://report.example.com/log",
        ),
        AppEnvironment(
            id = EnvIds.MIRROR, name = "镜像",
            apiBaseUrl = "https://mirror-api.example.com/v1",
            h5BaseUrl = "https://mirror-m.example.com",
            trackerUrl = "https://mirror-report.example.com/log",
        ),
        AppEnvironment(
            id = EnvIds.PRE, name = "预发布",
            apiBaseUrl = "https://pre-api.example.com/v1",
            h5BaseUrl = "https://pre-m.example.com",
            trackerUrl = "https://pre-report.example.com/log",
        ),
    )
}
