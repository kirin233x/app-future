package com.carai.app.core.crash

import kotlinx.coroutines.CancellationException
import com.carai.app.core.json.jsonBody
import com.carai.app.core.log.LogLevel
import com.carai.app.core.log.LogSink
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.Interceptor
import com.carai.app.core.result.AppResult
import com.carai.app.core.tracker.TrackEvent
import com.carai.app.core.tracker.TrackType
import com.carai.app.core.tracker.TrackerProvider
import kotlinx.serialization.Serializable

/** 默认上报通道：`POST {path}`，body `{records:[CrashRecord]}`，2xx 即成功。接口是占位，后端约定后改这里 */
class HttpCrashUploader(private val http: HttpClient, private val path: String = "/client/crashes") : CrashUploader {
    @Serializable
    private data class Body(val records: List<CrashRecord>)

    override suspend fun upload(records: List<CrashRecord>): Boolean =
        http.requestText(HttpMethod.POST, path, body = jsonBody(Body(records))) is AppResult.Success
}

/** 点击埋点 → 面包屑（页面切换由 BasePage 记录：埋点在用户同意隐私协议前是关闭的） */
internal class CrashTrackerProvider(private val crash: () -> CrashReporter) : TrackerProvider {
    override val name = "crash"
    override fun track(event: TrackEvent) {
        if (event.type == TrackType.CLICK) crash().breadcrumb(CrashReporter.TYPE_CLICK, event.name)
    }
}

/** 警告以上的日志 → 面包屑。网络日志除外：由 [CrashHttpInterceptor] 记录，不含查询参数 */
internal class CrashLogSink(private val crash: () -> CrashReporter) : LogSink {
    override val retained: Boolean get() = true

    override fun log(level: LogLevel, tag: String, message: String, throwable: Throwable?) {
        if (level.priority < LogLevel.WARN.priority || tag == "Crash" || tag == "Http") return
        crash().breadcrumb(CrashReporter.TYPE_LOG, "$tag: $message")
    }
}

/** 网络请求 → 面包屑。只记方法、路径和状态码：查询参数和 body 可能有个人信息 */
class CrashHttpInterceptor(private val crash: CrashReporter) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): HttpResponse {
        val r = chain.request
        val what = "${r.method} ${r.url.substringBefore('?').substringAfter("://").substringAfter('/')}"
        return try {
            chain.proceed(r).also { crash.breadcrumb(CrashReporter.TYPE_HTTP, "$what ${it.status}") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            crash.breadcrumb(CrashReporter.TYPE_HTTP, "$what ${e::class.simpleName}")
            throw e
        }
    }
}
