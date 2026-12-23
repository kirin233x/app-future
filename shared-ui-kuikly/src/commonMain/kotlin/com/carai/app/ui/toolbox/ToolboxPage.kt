package com.carai.app.ui.toolbox

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.demo.DemoScaffold
import com.carai.app.ui.demo.section
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppDivider
import com.carai.app.uikit.components.InfoRow
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.router.Router
import com.carai.app.ui.toolbox.catalog.Catalog
import com.carai.app.uikit.components.EntryGrid
import com.carai.app.uikit.components.EntryItem
import com.tencent.kuikly.core.annotations.Page

/** 开发工具箱：底座每项能力 / 组件的演示入口（仅 debug 包在「我的」里显示） */
@Page(Pages.TOOLBOX)
internal class ToolboxPage : AppPage() {
    @Composable
    override fun Content() {
        val env by graph.env.current.collectAsState()
        DemoScaffold("工具箱", topInset, bottomInset) {
            Catalog.groups.filter { it.demos.isNotEmpty() }.forEach { group ->
                section("组件 · ${group.title}") {
                    EntryGrid(group.demos.map { EntryItem(it.id, it.title, it.icon) }) { Router.open(Pages.COMPONENT_DEMO, mapOf("id" to it.key)) }
                }
            }
            section("运行环境") {
                InfoRow("环境", env.name + if (graph.config.useMockApi) "（Mock 接口）" else "")
                InfoRow("平台", graph.core.device.platformName + " " + graph.core.device.osVersion)
                ListItem("调试面板", "环境 / 日志 / 埋点", onClick = { Router.open(Pages.DEBUG) })
            }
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
                ListItem("前置条件：先登录再打开个人资料", onClick = { Router.open(Pages.PROFILE) })
                AppDivider()
                ListItem("前置条件：登录 → 控车协议 → 绑车 → 控车", onClick = { Router.openUrl("carai://vehicle_control") })
                AppDivider()
                ListItem("原生页面 + 共享逻辑（native/profile）", onClick = { Router.open(Pages.NATIVE_PROFILE, mapOf("from" to "toolbox")) })
                AppDivider()
                ListItem("URL 跳转 carai://demo_network?from=url", onClick = { Router.openUrl("carai://demo_network?from=url") })
            }
        }
    }
}
