package com.carai.app.ui.toolbox

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.ui.toolbox.catalog.Catalog
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.EntryGrid
import com.carai.app.uikit.components.EntryItem
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.SearchBar
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

private class Entry(val title: String, val subtitle: String, val icon: IconData, val open: () -> Unit)

private fun page(title: String, subtitle: String, icon: IconData, page: String) = Entry(title, subtitle, icon) { Router.push(page) }

/** 底座能力演示。新增能力在这里加一行 */
private val capabilities = listOf(
    page("网络", "GET / POST / 上传 / 下载", AppIcons.GLOBE, Pages.DEMO_NETWORK),
    page("存储", "MMKV / 文件", AppIcons.DATABASE, Pages.DEMO_STORAGE),
    page("安全", "脱敏 / 摘要 / AES / RSA", AppIcons.SHIELD, Pages.DEMO_SECURITY),
    page("设备", "权限 / 定位 / 埋点 / 系统", AppIcons.DEVICE, Pages.DEMO_DEVICE),
    page("系统与媒体", "选图 / 选视频 / 录音 / 生物识别 / 拨号分享 / 地图 / 缓存 / 事件 / 轮询", AppIcons.CAMERA, Pages.DEMO_CAPABILITY),
    page("平台能力", "安全存储 / 扫码 / 通知 / 屏幕控制 / 数据库 / 长连接 / 升级 / 草稿", AppIcons.KEY, Pages.DEMO_PLATFORM),
    page("分页列表", "下拉刷新 / 加载更多 / 瀑布流", AppIcons.LAYERS, Pages.DEMO_PAGING),
    page("3D 车模", "开关车门 / 图片涂装 / 换场景", AppIcons.CAR, Pages.DEMO_CAR_MODEL),
    page("崩溃 / 语言 / 离线 / 主题", "崩溃监控、国际化、离线缓存、序列化", AppIcons.BUG, Pages.DEMO_INFRA),
)

private val routes = listOf(
    page("路由与 Deep Link", "push / replace / backTo / toMain / 外部链接", AppIcons.ROUTE, Pages.DEMO_ROUTER),
    page("前置条件：登录", "先登录再打开个人资料", AppIcons.USER, Pages.PROFILE),
    Entry("前置条件：多级", "登录 → 控车协议 → 绑车 → 充电设置", AppIcons.CAR) { Router.push(Pages.CHARGE_SETTINGS) },
    Entry("原生页面 + 共享逻辑", "native/profile", AppIcons.CODE) { Router.push(Pages.NATIVE_PROFILE, mapOf("from" to "toolbox")) },
)

/** 开发工具箱：组件目录（可搜索）+ 底座能力 + 路由（入口在「我的」最下面，上架前要隐藏） */
@Page(Pages.TOOLBOX)
internal class ToolboxPage : AppPage() {
    @Composable
    override fun Content() {
        val env by graph.env.current.collectAsState()
        var keyword by remember { mutableStateOf("") }
        val groups = remember(keyword) { Catalog.search(keyword).filter { it.demos.isNotEmpty() } }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar("工具箱", topInset, subtitle = "${Catalog.groups.sumOf { it.demos.size }} 个组件")
            Box(Modifier.fillMaxWidth().background(AppColors.cardBg).padding(start = 16.dp, end = 16.dp, bottom = AppDimens.space2)) {
                SearchBar(keyword, { keyword = it }, placeholder = "搜索组件，中英文都可以")
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = (bottomInset + 16).dp),
                verticalArrangement = Arrangement.spacedBy(AppDimens.gap),
            ) {
                if (keyword.isBlank()) {
                    item(key = "env") {
                        CellGroup {
                            ListItem(
                                "调试面板", icon = AppIcons.SLIDERS, subtitle = "环境 / 日志 / 埋点 / 崩溃记录",
                                value = env.name + when { !graph.config.useMockApi -> ""; graph.apiSources.active.isEmpty() -> " · Mock"; else -> " · 部分 Mock" }, onClick = { Router.push(Pages.DEBUG) },
                            )
                        }
                    }
                }
                if (groups.isEmpty()) item(key = "empty") { EmptyView("没有找到「$keyword」", icon = AppIcons.SEARCH) }
                groups.forEach { group ->
                    item(key = group.title) {
                        AppCard("${group.title} · ${group.demos.size}") {
                            EntryGrid(group.demos.map { EntryItem(it.id, it.title, it.icon) }) { Router.push(Pages.COMPONENT_DEMO, mapOf("id" to it.key)) }
                        }
                    }
                }
                if (keyword.isBlank()) {
                    item(key = "capabilities") { Entries("底座能力", capabilities) }
                    item(key = "routes") { Entries("路由", routes) }
                }
            }
        }
    }

    @Composable
    private fun Entries(title: String, entries: List<Entry>) {
        CellGroup(title) { entries.forEach { ListItem(it.title, icon = it.icon, subtitle = it.subtitle, onClick = it.open) } }
    }
}
