package com.carai.app.domain.env

import com.carai.app.core.net.AkSkSigner
import com.carai.app.core.net.HostRule
import com.carai.app.core.net.Url
import com.carai.app.core.time.AppClock
import com.carai.app.domain.AppConfig

/**
 * 各域名的专属请求头和证书，都登记在这里，对所有 HttpClient 生效。
 *
 * 自签名的接口加一条（证书是公开内容，可以写在代码里；私钥不能）：
 * ```
 * HostRule(listOf("inner.x.com"), tls = TlsTrust(certificates = listOf(INNER_CA_PEM)))
 * HostRule(listOf("dev.x.com"), tls = TlsTrust.SKIP)                      // 不校验，只在调试包生效
 * ```
 */
object ApiHosts {
    fun rules(config: AppConfig, clock: AppClock): List<HostRule> = listOfNotNull(
        // 联调服务器常是 http，正式包只给 https 签名
        if (config.apiAccessKey.isBlank() || config.apiSecretKey.isBlank()) null
        else HostRule(businessHosts(config), headers = AkSkSigner(config.apiAccessKey, config.apiSecretKey, clock)::headers, allowHttp = config.debug),
    )

    private fun businessHosts(config: AppConfig) = AppEnvironments.all(config.apiBaseUrl).map { Url.host(it.apiBaseUrl) }.distinct()
}
