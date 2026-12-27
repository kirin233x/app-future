package com.carai.app.core.trace

import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.Interceptor
import com.carai.app.core.perf.PerfHttpInterceptor

/** 每次真正发出的请求记一步，放在重试之内。只对 [trusted] 的地址带 `traceparent`，图片站、大模型、第三方收不到 */
class TraceInterceptor(private val trusted: (url: String) -> Boolean) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): HttpResponse {
        val r = chain.request
        return span("${r.method.name} ${PerfHttpInterceptor.template(r.url)}", { mapOf("status" to it.status) }, { it.status >= 400 }) { header ->
            chain.proceed(if (header != null && trusted(r.url)) r.newBuilder().header("traceparent", header).build() else r)
        }
    }
}
