package com.carai.app.ui.me

import com.carai.app.uikit.icons.AppIcons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.carai.app.core.util.Formats
import com.carai.app.core.util.maskPhone
import com.carai.app.domain.AppGraph
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.TitleText
import com.carai.app.ui.main.MainInsets
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.Avatar
import com.carai.app.uikit.components.EntryGrid
import com.carai.app.uikit.components.EntryItem
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.TabBarScrollEffect
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.router.rememberLinkOpener
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp

/** 我的：账号 + 资产 + 常用功能 + 设置 */
@Composable
internal fun MeTab(graph: AppGraph, insets: MainInsets) {
    val session by graph.sessionManager.state.collectAsState()
    val openLink = rememberLinkOpener()
    val user = session?.user
    val list = rememberLazyListState()
    TabBarScrollEffect(list)
    LazyColumn(
        Modifier.fillMaxSize().background(AppColors.pageBg),
        state = list,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = (insets.top + 16).dp, bottom = insets.bottom.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "user") {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp).throttleClick { if (user == null) Router.push(Pages.LOGIN) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Avatar(user?.avatar, user?.nickname.orEmpty(), size = 56.dp)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TitleText(user?.nickname ?: "登录 / 注册")
                    HintText(user?.phone?.maskPhone() ?: "登录后同步车辆、订单与权益")
                }
            }
        }
        if (user != null) item(key = "assets") { AssetsCard(graph, user.id) }
        item(key = "entries") {
            AppCard("常用功能") {
                EntryGrid(
                    listOf(
                        EntryItem("garage", "我的车辆", AppIcons.CAR), EntryItem("orders", "我的订单", AppIcons.TAB_MALL),
                        EntryItem("posts", "我的发布", AppIcons.COMMENT), EntryItem("favorites", "我的收藏", AppIcons.STAR),
                    ),
                ) { openLink(if (it.key == "garage") "carai://${Pages.VEHICLE_CONTROL}" else null) }
            }
        }
        item(key = "more") {
            CellGroup {
                ListItem("设置", icon = AppIcons.SETTINGS, onClick = { Router.push(Pages.SETTINGS) })
                ListItem("联系客服", icon = AppIcons.HEADSET, onClick = { graph.core.system.dial("4000000000") })
                if (graph.config.debug) {
                    ListItem("开发工具箱", "仅调试包可见", icon = AppIcons.WRENCH, onClick = { Router.push(Pages.TOOLBOX) })
                }
            }
        }
    }
}

@Composable
private fun AssetsCard(graph: AppGraph, uid: String) {
    val assets = rememberResource(uid) { graph.userRepository.assets() }
    val a = assets.value
    AppCard {
        Row(Modifier.fillMaxWidth()) {
            listOf("积分" to a?.points, "优惠券" to a?.coupons?.toLong(), "订单" to a?.orders?.toLong(), "消息" to a?.unreadMessages?.toLong()).forEach { (label, n) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TitleText(n?.let { Formats.count(it) } ?: "-")
                    HintText(label)
                }
            }
        }
    }
}
