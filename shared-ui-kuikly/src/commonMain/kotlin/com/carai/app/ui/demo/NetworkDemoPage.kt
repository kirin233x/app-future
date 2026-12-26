package com.carai.app.ui.demo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.carai.app.uikit.util.rememberSafeScope
import androidx.compose.runtime.setValue
import com.carai.app.core.json.PrettyJson
import com.carai.app.core.json.asBoolean
import com.carai.app.core.json.parseJsonOrNull
import com.carai.app.core.json.path
import com.carai.app.core.json.toJsonElement
import com.carai.app.core.net.HttpCache
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MultipartPart
import com.carai.app.core.result.AppResult
import com.carai.app.core.storage.Paths
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Ids
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.InfoRow
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

/** 网络演示：原生网络栈（OkHttp / Alamofire / 鸿蒙 http）+ Mock 业务接口 */
@Page(Pages.DEMO_NETWORK)
internal class NetworkDemoPage : AppPage() {
    @Composable
    override fun Content() {
        val scope = rememberSafeScope()
        var out by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var progress by remember { mutableStateOf("") }
        val httpbin = remember { graph.core.httpClient(HttpConfig(baseUrl = "https://httpbin.org", timeoutSeconds = 20)) }

        fun run(block: suspend () -> String) {
            scope.launch {
                busy = true
                out = block()
                busy = false
            }
        }

        fun <T> AppResult<T>.show(f: (T) -> String = { it.toString() }) = when (this) {
            is AppResult.Success -> f(value)
            is AppResult.Failure -> "失败：${error.userMessage}"
        }

        fun pretty(text: String) = parseJsonOrNull(text)?.let { PrettyJson.encodeToString(JsonElement.serializer(), it) }?.take(600) ?: text.take(600)

        DemoScaffold("网络", topInset, bottomInset) {
            section("说明") {
                InfoRow("来源参数", params.optString("from").ifBlank { "-" })
                InfoRow("业务环境", graph.env.current.value.name + " " + graph.env.current.value.apiBaseUrl)
            }
            section("真实请求（httpbin.org）") {
                AppButton("GET /get", Modifier.fillMaxWidth(), loading = busy) {
                    run { httpbin.requestText(HttpMethod.GET, "/get", mapOf("q" to "kuikly")).show(::pretty) }
                }
                AppButton("POST JSON /post", Modifier.fillMaxWidth(), loading = busy, variant = ButtonVariant.Secondary) {
                    run {
                        httpbin.requestText(HttpMethod.POST, "/post", body = mapOf("vin" to "LSVAB1234", "cmd" to "unlock").toJsonElement())
                            .show(::pretty)
                    }
                }
                AppButton("gzip（响应自动解压）", Modifier.fillMaxWidth(), loading = busy, variant = ButtonVariant.Secondary) {
                    run { httpbin.requestJson(HttpMethod.GET, "/gzip").show { "服务端压缩：${it.path("gzipped").asBoolean()}\n" + pretty(it.toString()) } }
                }
                AppButton("自签名证书（应当被拒绝）", Modifier.fillMaxWidth(), loading = busy, variant = ButtonVariant.Secondary) {
                    run {
                        when (val r = httpbin.requestRaw(HttpMethod.GET, "https://self-signed.badssl.com/")) {
                            is AppResult.Success -> (if (graph.httpDebug.skipTlsVerify) "已连上：调试面板里打开了跳过证书校验" else "异常：没有登记证书却连上了") + "（${r.value.status}）"
                            is AppResult.Failure -> (if ("证书" in r.error.message) "已拒绝，符合预期。登记证书后可访问，见 domain/env/ApiHosts.kt\n" else "没连上，无法判断：\n") + r.error.message
                        }
                    }
                }
                AppButton("上传文件（multipart）", Modifier.fillMaxWidth(), loading = busy, variant = ButtonVariant.Secondary) {
                    run {
                        val files = graph.core.files
                        val path = Paths.join(files.cacheDir, "upload_demo.txt")
                        files.writeText(path, "hello kuikly ".repeat(2000))
                        httpbin.upload(
                            "/post",
                            listOf(MultipartPart.field("desc", "demo"), MultipartPart.file("file", path, contentType = "text/plain")),
                            onProgress = { progress = "上传 ${(it.fraction * 100).toInt()}%" },
                        ).show { "status=${it.status}\n" + pretty(it.body.decodeToString()) }
                    }
                }
                AppButton("下载 100KB", Modifier.fillMaxWidth(), loading = busy, variant = ButtonVariant.Secondary) {
                    run {
                        val save = Paths.join(graph.core.files.cacheDir, "download_${Ids.short()}.bin")
                        httpbin.download("https://httpbin.org/bytes/102400", save, onProgress = { progress = "下载 ${it.bytes / 1024}KB / ${it.total / 1024}KB" })
                            .show { "已保存：$it\n大小：${graph.core.files.size(it)} 字节" }
                    }
                }
                AppButton("断点续传（下载中退出，再点会接着下）", Modifier.fillMaxWidth(), loading = busy, variant = ButtonVariant.Secondary) {
                    run {
                        val save = Paths.join(graph.core.files.cacheDir, "resume_demo.bin")
                        httpbin.download("https://httpbin.org/range/102400?duration=10", save, resume = true, onProgress = { progress = "下载 ${it.bytes / 1024}KB / ${it.total / 1024}KB" })
                            .show { "已保存：$it\n大小：${graph.core.files.size(it)} 字节" }
                    }
                }
                AppButton("流式响应（SSE）", Modifier.fillMaxWidth(), loading = busy, variant = ButtonVariant.Secondary) {
                    run {
                        var count = 0
                        httpbin.sse(HttpMethod.GET, "https://postman-echo.com/server-events/5") { e -> out = "第 ${++count} 条：${e.data}" }
                            .show { "服务端结束，共 $count 条" }
                    }
                }
                if (progress.isNotEmpty()) InfoRow("进度", progress)
            }
            section("业务接口（AppGraph.apiClient，Mock 时走 MockApi）") {
                AppButton("GET /app/echo", Modifier.fillMaxWidth(), loading = busy) {
                    run { graph.apiClient.requestText(HttpMethod.GET, "/app/echo", mapOf("t" to Ids.short())).show { it.take(300) } }
                }
            }
            section("接口缓存（存在 MMKV，断网也能显示）") {
                AppButton("请求并存下来", Modifier.fillMaxWidth(), loading = busy) {
                    run { graph.apiClient.requestJson(HttpMethod.GET, "/app/echo", headers = HttpCache.STORE).show { "【网络】" + it.toString().take(300) } }
                }
                AppButton("读缓存（不发请求）", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
                    val saved = graph.apiClient.cached("/app/echo", JsonElement.serializer())
                    out = saved?.let { "【缓存，存于 ${DateTimes.formatMillis(it.savedAtMillis, "HH:mm:ss")}】" + it.value.toString().take(300) } ?: "没有缓存，先点上面的按钮"
                }
                AppButton("删除缓存", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { graph.apiClient.removeCached("/app/echo"); out = "已删除" }
            }
            section("结果") { Output(out) }
        }
    }
}
