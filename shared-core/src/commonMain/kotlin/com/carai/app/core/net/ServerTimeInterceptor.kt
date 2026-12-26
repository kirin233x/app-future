package com.carai.app.core.net

import com.carai.app.core.log.Log
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.ServerClock
import kotlin.math.abs

/**
 * 用响应头 `Date` 校准 [server]。手机时间不准时签名会被拒绝（401 / 403）：校准后重新签名，自动再发一次。
 * 放在登录态拦截器之后（先排除时间问题，再考虑换令牌）、域名规则之前（重发时会重新签名）。
 *
 * @param accepts 只相信业务接口，不让别的域名改时间
 */
class ServerTimeInterceptor(
    private val server: ServerClock,
    private val device: AppClock,
    private val accepts: (url: String) -> Boolean,
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): HttpResponse {
        val req = chain.request
        if (!accepts(req.url)) return chain.proceed(req)
        val sentAt = device.nowMillis()
        val res = chain.proceed(req)
        val date = res.header("Date")
        // Age 说明是 CDN 缓存的响应，Date 是旧的
        if (date == null || (res.header("Age")?.toLongOrNull() ?: 0) > 0) return res
        val changed = server.calibrate(date, sentAt, device.nowMillis())
        if (res.status !in REJECTED || changed < RESEND_MS) return res
        Log.w("Http", "手机时间和服务器差 ${abs(server.offsetMillis) / 1000} 秒，已校准并重发")
        return chain.proceed(req)
    }

    private companion object {
        val REJECTED = setOf(401, 403)
        const val RESEND_MS = 30_000L
    }
}
