package com.carai.app.ui.demo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.db.sql
import com.carai.app.core.json.asString
import com.carai.app.core.net.socket.SocketClient
import com.carai.app.core.net.socket.SocketRequest
import com.carai.app.core.notify.LocalNotification
import com.carai.app.core.notify.NotifyChannel
import com.carai.app.core.platform.ScreenOrientation
import com.carai.app.core.result.AppResult
import com.carai.app.core.update.UpdateInfo
import com.carai.app.core.update.UpdateState
import com.carai.app.core.util.Ids
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.rememberScanner
import com.carai.app.ui.common.showUpdate
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppSwitch
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.InfoRow
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.AppTextField
import com.carai.app.uikit.util.KeepScreenOn
import com.carai.app.uikit.util.LockOrientation
import com.carai.app.uikit.util.ScreenBrightness
import com.carai.app.uikit.util.SecureScreen
import com.carai.app.uikit.util.rememberSafeScope
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.serializer

/** 平台能力演示：安全存储、扫码、通知与推送、屏幕控制、数据库、长连接、版本升级、草稿与历史 */
@Page(Pages.DEMO_PLATFORM)
internal class PlatformDemoPage : AppPage() {
    // 库对象要长期复用，不能在重组里反复创建
    private val db by lazy {
        graph.core.database("demo", listOf(listOf(sql("CREATE TABLE note(id TEXT PRIMARY KEY, text TEXT NOT NULL, time INTEGER NOT NULL)"))))
    }

    @Composable
    override fun Content() {
        val core = graph.core
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope("platform_demo")
        var out by remember { mutableStateOf("") }

        DemoScaffold("平台能力", topInset, bottomInset) {
            section("安全存储（SecureStore）") {
                Buttons(
                    "写入" to { out = if (core.secure.put("demo", Ids.short())) "已加密写入" else "系统密钥库不可用" },
                    "读取" to { out = "读到：${core.secure.get("demo") ?: "（空）"}" },
                    "删除" to { core.secure.remove("demo"); out = "已删除" },
                )
            }
            section("扫码（ScanService）") {
                val scan = rememberScanner(graph)
                AppButton("扫一扫", Modifier.fillMaxWidth()) { scan() }
            }
            section("通知与推送（Notifications）") {
                Buttons(
                    "申请权限" to { scope.launch { out = if (core.notifications.requestPermission() is AppResult.Success) "已允许通知" else "未允许通知" } },
                    "发一条" to {
                        core.notifications.show(LocalNotification("demo", "车辆已锁好", "点击查看车况", NotifyChannel.VEHICLE, "carai://home?tab=car"))
                        out = "已发送，点击通知会回到爱车页"
                    },
                    "推送令牌" to {
                        scope.launch {
                            out = when (val r = core.notifications.refreshToken()) {
                                is AppResult.Success -> "${r.value.provider}：${r.value.token.take(12)}…"
                                is AppResult.Failure -> r.error.userMessage
                            }
                        }
                    },
                )
            }
            section("屏幕控制（离开页面自动还原）") { ScreenControls() }
            section("数据库（Database）") {
                Buttons(
                    "插入" to {
                        scope.launch {
                            val now = core.clock.nowMillis()
                            db.transaction(List(100) { sql("INSERT INTO note(id, text, time) VALUES(?,?,?)", Ids.uuid(), "笔记 $it", now + it) })
                            out = "已插入 100 条"
                        }
                    },
                    "查询" to {
                        scope.launch {
                            val total = db.query("SELECT COUNT(*) AS n FROM note") { it["n"].asString() }.firstOrNull()
                            val rows = db.query("SELECT text FROM note ORDER BY time DESC LIMIT ?", 5) { it["text"].asString() }
                            out = "共 $total 条\n${rows.joinToString("\n")}"
                        }
                    },
                    "清空" to { scope.launch { db.execute("DELETE FROM note"); out = "已清空" } },
                )
            }
            section("长连接（SocketClient）") { SocketDemo() }
            section("版本升级（UpdateChecker）") {
                val info = UpdateInfo("2.0.0", "", "1. 车况实时推送\n2. 折叠屏双栏布局\n3. 修复已知问题", "https://example.com/download")
                AppButton("预览可选升级", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { scope.launch { showUpdate(graph, overlay, UpdateState.Available(info)) } }
            }
            section("草稿与搜索历史（DraftBox / RecentList）") { DraftDemo() }
            section("输出") { Output(out) }
        }
    }

    @Composable
    private fun Buttons(vararg actions: Pair<String, () -> Unit>) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.forEach { (text, onClick) -> AppButton(text, Modifier.weight(1f), variant = ButtonVariant.Secondary, onClick = onClick) }
        }
    }

    @Composable
    private fun ScreenControls() {
        var awake by remember { mutableStateOf(false) }
        var secure by remember { mutableStateOf(false) }
        var bright by remember { mutableStateOf(false) }
        var landscape by remember { mutableStateOf(false) }
        KeepScreenOn(awake)
        SecureScreen(secure)
        ScreenBrightness(1f, bright)
        LockOrientation(ScreenOrientation.LANDSCAPE, landscape)
        ListItem("屏幕常亮", showArrow = false, trailing = { AppSwitch(awake, { awake = it }) })
        ListItem("禁止截屏", showArrow = false, trailing = { AppSwitch(secure, { secure = it }) })
        ListItem("最高亮度", showArrow = false, trailing = { AppSwitch(bright, { bright = it }) })
        ListItem("锁定横屏", showArrow = false, trailing = { AppSwitch(landscape, { landscape = it }) })
    }

    /** 连公共回显服务：发什么收什么 */
    @Composable
    private fun SocketDemo() {
        val scope = rememberSafeScope("socket_demo")
        val client = remember {
            SocketClient(graph.core.socketEngine, flowOf("demo"), graph.core.lifecycle, graph.core.network) { SocketRequest("wss://echo.websocket.org") }
        }
        val state by client.state.collectAsState()
        var job by remember { mutableStateOf<Job?>(null) }
        var last by remember { mutableStateOf("") }
        InfoRow("状态", state.name)
        InfoRow("最近消息", last.ifEmpty { "-" })
        Buttons(
            (if (job == null) "连接" else "断开") to {
                val running = job
                if (running == null) job = scope.launch { launch { client.messages.collect { last = it.take(40) } }; client.start(this) }
                else { running.cancel(); job = null }
            },
            "发送" to { if (!client.send("hello ${Ids.short()}")) last = "还没连上" },
        )
    }

    @Composable
    private fun DraftDemo() {
        val drafts = graph.core.drafts
        val history = remember { graph.searchHistory("demo") }
        val items by history.items.collectAsState()
        var text by remember { mutableStateOf(drafts.load("demo", String.serializer()).orEmpty()) }
        AppTextField(text, { text = it; drafts.save("demo", it, String.serializer()) }, "输入后退出再进来，内容还在", Modifier.fillMaxWidth())
        Buttons(
            "加入历史" to { history.add(text) },
            "清空" to { history.clear(); drafts.remove("demo"); text = "" },
        )
        InfoRow("历史", items.joinToString("、").ifEmpty { "-" })
    }
}
