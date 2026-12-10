package com.carai.app.ui.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.carai.app.core.json.AppJson
import com.carai.app.core.kv.KvIds
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.result.AppResult
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Ids
import com.carai.app.core.util.maskPhone
import com.carai.app.domain.AppGraph
import com.carai.app.ui.base.BasePage
import com.carai.app.ui.components.AppButton
import com.carai.app.ui.components.AppCard
import com.carai.app.ui.components.AppTopBar
import com.carai.app.ui.components.InfoRow
import com.carai.app.ui.router.Pages
import com.carai.app.ui.router.Router
import com.carai.app.ui.theme.AppColors
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * 首页 = 基建自检页：演示登录态、MMKV、网络、日期、设备信息的用法，新同学可以照着写业务页。
 */
@Page(Pages.HOME)
internal class HomePage : BasePage() {
    @Composable
    override fun Content() {
        HomeScreen(graph, topInset, bottomInset)
    }
}

@Composable
private fun HomeScreen(graph: AppGraph, topInset: Float, bottomInset: Float) {
    val session by graph.sessionManager.state.collectAsState()
    val scope = rememberCoroutineScope()
    var launchCount by remember { mutableStateOf(0) }
    var kvCounter by remember { mutableStateOf(0) }
    var apiResult by remember { mutableStateOf("未请求") }
    var realResult by remember { mutableStateOf("未请求") }
    var loadingApi by remember { mutableStateOf(false) }
    var loadingReal by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(graph.clock.now()) }
    val openedAt = remember { graph.clock.now() }
    val kv = remember { graph.core.kv(KvIds.DEFAULT) }

    LaunchedEffect(Unit) {
        // KV 只能在页面创建完成后访问：放在 LaunchedEffect / 事件回调里
        launchCount = graph.settings.recordLaunch()
        kvCounter = kv.getInt("demo_counter")
        while (true) {
            delay(1000)
            now = graph.clock.now()
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().background(AppColors.pageBg),
        contentPadding = com.tencent.kuikly.compose.foundation.layout.PaddingValues(bottom = (bottomInset + 24).dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { AppTopBar("CarAI", topInset, showBack = false) }

        item {
            Section("账号（登录态 · SessionManager）") {
                val s = session
                if (s == null) {
                    InfoRow("状态", "未登录", AppColors.warning)
                    AppButton("去登录", Modifier.fillMaxWidth()) { Router.open(Pages.LOGIN) }
                } else {
                    InfoRow("昵称", s.user.nickname)
                    InfoRow("手机号", s.user.phone.maskPhone())
                    InfoRow("过期时间", if (s.expiresAtMillis > 0) DateTimes.formatMillis(s.expiresAtMillis) else "永久")
                    AppButton("退出登录", Modifier.fillMaxWidth(), secondary = true) { graph.logout() }
                }
            }
        }

        item {
            Section("AI 助手") {
                InfoRow("说明", "生成式 UI 车控助手（GenUI Demo）")
                AppButton("打开 AI 助手", Modifier.fillMaxWidth()) { Router.open(Pages.GENUI) }
            }
        }

        item {
            Section("存储（MMKV）") {
                InfoRow("首页打开次数", "$launchCount（KV 持久化，重启累加）")
                InfoRow("计数器", kvCounter.toString())
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AppButton("+1", Modifier.weight(1f)) {
                        kvCounter += 1
                        kv.putInt("demo_counter", kvCounter)
                    }
                    AppButton("清零", Modifier.weight(1f), secondary = true) {
                        kv.remove("demo_counter")
                        kvCounter = kv.getInt("demo_counter")
                    }
                }
            }
        }

        item {
            Section("网络（HttpClient）") {
                InfoRow("Mock 接口", apiResult)
                AppButton("请求 Mock 接口 /app/echo", Modifier.fillMaxWidth(), loading = loadingApi) {
                    scope.launch {
                        loadingApi = true
                        apiResult = when (val r = graph.apiClient.requestText(HttpMethod.GET, "/app/echo", mapOf("t" to Ids.short()))) {
                            is AppResult.Success -> r.value.take(120)
                            is AppResult.Failure -> r.error.userMessage
                        }
                        loadingApi = false
                    }
                }
                InfoRow("真实网络", realResult)
                AppButton("请求 httpbin.org（原生网络栈）", Modifier.fillMaxWidth(), loading = loadingReal, secondary = true) {
                    scope.launch {
                        loadingReal = true
                        val client = graph.core.httpClient(HttpConfig(baseUrl = "https://httpbin.org", timeoutSeconds = 15))
                        realResult = when (val r = client.requestText(HttpMethod.GET, "/get", mapOf("from" to "kuikly"))) {
                            is AppResult.Success -> runCatching {
                                AppJson.parseToJsonElement(r.value).toString().take(120)
                            }.getOrDefault(r.value.take(120))
                            is AppResult.Failure -> r.error.userMessage
                        }
                        loadingReal = false
                    }
                }
            }
        }

        item {
            Section("日期（DateTimes）") {
                InfoRow("当前时间", DateTimes.format(now, "yyyy-MM-dd HH:mm:ss"))
                InfoRow("页面打开于", DateTimes.relative(openedAt, now))
                InfoRow("今天", DateTimes.format(now, "M月d日") + " " + DateTimes.weekdayName(now.toLocalDateTime(TimeZone.currentSystemDefault()).dayOfWeek))
            }
        }

        item {
            Section("设备（PlatformServices）") {
                val d = graph.core.device
                InfoRow("平台", d.platformName)
                InfoRow("系统版本", d.osVersion.ifBlank { "-" })
                InfoRow("App 版本", d.appVersion.ifBlank { "-" })
                InfoRow("机型", d.deviceModel.ifBlank { "-" })
                InfoRow("屏幕", "${d.screenWidth.toInt()} × ${d.screenHeight.toInt()}")
                InfoRow("接口环境", if (graph.config.useMockApi) "Mock" else graph.config.apiBaseUrl)
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        AppCard(title) { content() }
    }
}
