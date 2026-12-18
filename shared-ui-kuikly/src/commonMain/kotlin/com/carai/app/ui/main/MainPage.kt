package com.carai.app.ui.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import com.carai.app.core.theme.ThemeMode
import com.carai.app.core.util.maskPhone
import com.carai.app.domain.AppGraph
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.demo.DemoScaffold
import com.carai.app.ui.demo.section
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppDivider
import com.carai.app.uikit.components.InfoRow
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.TabItem
import com.carai.app.uikit.components.TabScaffold
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** App 主页：底部 Tab（首页 / 工具箱 / 我的） */
@Page(Pages.HOME)
internal class MainPage : AppPage() {
    @Composable
    override fun Content() {
        val tabs = listOf(
            TabItem("home", "首页", "⌂"),
            TabItem("toolbox", "工具箱", "▦"),
            TabItem("mine", "我的", "☺", badge = if (graph.sessionManager.isLoggedIn) null else ""),
        )
        TabScaffold(tabs, bottomInset, onTabChanged = { graph.core.tracker.click("main_tab", mapOf("tab" to it.key)) }) { key ->
            when (key) {
                "home" -> HomeTab(graph, topInset)
                "toolbox" -> ToolboxTab(topInset)
                else -> MineTab(graph, topInset)
            }
        }
    }
}

@Composable
private fun HomeTab(graph: AppGraph, topInset: Float) {
    val session by graph.sessionManager.state.collectAsState()
    val env by graph.env.current.collectAsState()
    DemoScaffold("CarAI", topInset, 0f, showBack = false) {
        section("欢迎") {
            InfoRow("用户", session?.user?.nickname ?: "未登录", if (session == null) AppColors.warning else AppColors.textBody)
            InfoRow("环境", env.name + if (graph.config.useMockApi) "（Mock 接口）" else "")
            InfoRow("平台", graph.core.device.platformName + " " + graph.core.device.osVersion)
        }
        section("AI 助手") {
            InfoRow("说明", "生成式 UI 车控助手（GenUI Demo）")
            AppButton("打开 AI 助手", Modifier.fillMaxWidth()) { Router.open(Pages.GENUI) }
        }
        section("路由拦截示例") {
            InfoRow("说明", "「个人资料」声明了 requireLogin，未登录会先跳登录页，登录后自动回来")
            AppButton("打开个人资料", Modifier.fillMaxWidth(), secondary = true) { Router.open(Pages.PROFILE) }
        }
    }
}

@Composable
private fun ToolboxTab(topInset: Float) {
    DemoScaffold("工具箱", topInset, 0f, showBack = false) {
        section("底座能力演示") {
            ListItem("网络：GET / POST / 上传 / 下载", onClick = { Router.open(Pages.DEMO_NETWORK) })
            AppDivider()
            ListItem("存储：MMKV / 文件", onClick = { Router.open(Pages.DEMO_STORAGE) })
            AppDivider()
            ListItem("安全：脱敏 / 摘要 / AES / RSA", onClick = { Router.open(Pages.DEMO_SECURITY) })
            AppDivider()
            ListItem("设备：权限 / 定位 / 埋点 / 系统", onClick = { Router.open(Pages.DEMO_DEVICE) })
            AppDivider()
            ListItem("组件：TabBar / 日期 / 城市 / 弹窗 / 防抖", onClick = { Router.open(Pages.DEMO_COMPONENTS) })
        }
        section("车控 App 底座") {
            ListItem("组件：Banner / 宫格 / 控车按钮 / 电量环 / 标签 / 价格 / 九宫格", onClick = { Router.open(Pages.DEMO_WIDGETS) })
            AppDivider()
            ListItem("能力：选图 / 生物识别 / 拨号分享 / 地图导航 / 缓存 / 事件 / 轮询", onClick = { Router.open(Pages.DEMO_CAPABILITY) })
            AppDivider()
            ListItem("分页：下拉刷新 / 加载更多 / 瀑布流", onClick = { Router.open(Pages.DEMO_PAGING) })
        }
        section("路由") {
            ListItem("原生页面 + 共享逻辑（native/profile）", onClick = { Router.open(Pages.NATIVE_PROFILE, mapOf("from" to "toolbox")) })
            AppDivider()
            ListItem("URL 跳转 carai://demo_network?from=url", onClick = { Router.openUrl("carai://demo_network?from=url") })
        }
    }
}

@Composable
private fun MineTab(graph: AppGraph, topInset: Float) {
    val session by graph.sessionManager.state.collectAsState()
    val mode by graph.core.theme.mode.collectAsState()
    val overlay = LocalOverlay.current
    val scope = rememberCoroutineScope()
    DemoScaffold("我的", topInset, 0f, showBack = false) {
        section("账号") {
            val s = session
            if (s == null) {
                AppButton("登录 / 注册", Modifier.fillMaxWidth()) { Router.open(Pages.LOGIN) }
            } else {
                InfoRow("昵称", s.user.nickname)
                InfoRow("手机号", s.user.phone.maskPhone())
                AppButton("退出登录", Modifier.fillMaxWidth(), secondary = true) {
                    scope.launch {
                        if (overlay.confirm("确定退出登录？", destructive = true, confirmText = "退出")) {
                            graph.logout()
                            overlay.toast("已退出")
                        }
                    }
                }
            }
        }
        section("主题") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { m ->
                    AppButton(m.label, Modifier.weight(1f), secondary = m != mode) { graph.core.theme.setMode(m) }
                }
            }
        }
        section("其他") {
            ListItem("系统设置（原生）", onClick = { graph.core.system.openAppSettings() })
            if (graph.config.debug) {
                AppDivider()
                ListItem("调试面板", "环境 / 日志 / 埋点", onClick = { Router.open(Pages.DEBUG) })
            }
        }
    }
}
