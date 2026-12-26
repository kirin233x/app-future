package com.carai.app.ui.me

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.util.Formats
import com.carai.app.core.util.maskPhone
import com.carai.app.domain.AppGraph
import com.carai.app.domain.config.Flags
import com.carai.app.domain.session.User
import com.carai.app.domain.web.WebScenes
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.rememberScanner
import com.carai.app.ui.common.MainInsets
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.Avatar
import com.carai.app.uikit.components.AvatarSize
import com.carai.app.uikit.components.BadgedBox
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.EntryGrid
import com.carai.app.uikit.components.EntryItem
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.Statistic
import com.carai.app.uikit.components.StatisticRow
import com.carai.app.uikit.components.TabBarScrollEffect
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.router.rememberLinkOpener
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.rememberPageVisible
import com.carai.app.uikit.util.throttleClick
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp

/** 我的：账号 + 资产 + 常用功能 + 设置 */
@Composable
internal fun MeTab(graph: AppGraph, insets: MainInsets) {
    val session by graph.sessionManager.state.collectAsState()
    val openLink = rememberLinkOpener(WebScenes.ACTIVITY.id)
    val scan = rememberScanner(graph)
    val scanEnabled by remember { graph.remoteConfig.flow(Flags.SCAN) }.collectAsState(graph.remoteConfig[Flags.SCAN])
    val user = session?.user
    val unread by graph.messageApi.unread.collectAsState(graph.messageApi.unreadNow)
    LaunchedEffect(user?.id) { graph.messageApi.refreshUnread() }
    val list = rememberLazyListState()
    TabBarScrollEffect(list)
    Box(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        Box(Modifier.fillMaxWidth().height(260.dp).background(Brush.verticalGradient(listOf(AppColors.brandSoft, AppColors.pageBg))))
        LazyColumn(
            Modifier.fillMaxSize(),
            state = list,
            contentPadding = readablePadding(top = (insets.top + 4).dp, bottom = insets.bottom.dp),
            verticalArrangement = Arrangement.spacedBy(AppDimens.gap),
        ) {
            item(key = "bar") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (scanEnabled) AppIconButton(AppIcons.SCAN, "扫一扫") { scan() }
                    BadgedBox(Formats.badge(unread), inset = 6.dp) { AppIconButton(AppIcons.BELL, "消息中心") { Router.push(Pages.MESSAGE_CENTER) } }
                    AppIconButton(AppIcons.SETTINGS, "设置") { Router.push(Pages.SETTINGS) }
                }
            }
            item(key = "user") { UserHeader(user) }
            item(key = "assets") { AssetsCard(graph, user?.id, unread) }
            item(key = "entries") {
                AppCard("常用功能") {
                    EntryGrid(
                        listOf(
                            EntryItem("garage", "我的车辆", AppIcons.CAR), EntryItem("orders", "我的订单", AppIcons.ORDER),
                            EntryItem("posts", "我的发布", AppIcons.EDIT), EntryItem("favorites", "我的收藏", AppIcons.STAR),
                            EntryItem("booking", "预约试驾", AppIcons.STEERING), EntryItem("charging", "充电地图", AppIcons.CHARGING_STATION),
                            EntryItem("coupons", "优惠券", AppIcons.COUPON), EntryItem("medals", "车主勋章", AppIcons.MEDAL),
                        ),
                    ) {
                        openLink(
                            when (it.key) {
                                "garage" -> "carai://${Pages.GARAGE}"
                                "posts" -> "carai://${Pages.MY_POSTS}?type=published"
                                "favorites" -> "carai://${Pages.MY_POSTS}?type=favorites"
                                "coupons" -> "carai://${Pages.COUPONS}"
                                "medals" -> "carai://${Pages.MEDALS}"
                                "orders" -> "carai://${Pages.ORDERS}"
                                "booking" -> "carai://${Pages.BOOKING}?type=test_drive"
                                "charging" -> "carai://${Pages.CHARGING_STATIONS}"
                                else -> null
                            },
                        )
                    }
                }
            }
            item(key = "more") {
                CellGroup {
                    ListItem("助手", "查车况、控车、找充电站", icon = AppIcons.SPARKLE, onClick = { Router.push(Pages.ASSISTANT) })
                    ListItem("我的关注", icon = AppIcons.HEART, onClick = { Router.push(Pages.FOLLOWING) })
                    ListItem("浏览记录", icon = AppIcons.HISTORY, onClick = { Router.push(Pages.BROWSING) })
                    ListItem("收货地址", icon = AppIcons.LOCATION, onClick = { Router.push(Pages.ADDRESSES) })
                    ListItem("意见反馈", icon = AppIcons.EDIT, onClick = { Router.push(Pages.FEEDBACK) })
                    ListItem("联系客服", "4000000000", icon = AppIcons.HEADSET, onClick = { graph.core.system.dial("4000000000") })
                    ListItem("设置", icon = AppIcons.SETTINGS, onClick = { Router.push(Pages.SETTINGS) })
                    // 开发阶段 release 包也显示；上架前改回只在 graph.config.debug 时显示（见 docs/HANDOFF.md）
                    ListItem("开发工具箱", "组件演示、调试面板", icon = AppIcons.WRENCH, onClick = { Router.push(Pages.TOOLBOX) })
                }
            }
        }
    }
}

@Composable
private fun UserHeader(user: User?) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = AppDimens.space2).throttleClick { Router.push(if (user == null) Pages.LOGIN else Pages.PROFILE) },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space4),
    ) {
        Avatar(user?.avatar, user?.nickname.orEmpty(), size = AvatarSize.XL)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
            Text(user?.nickname ?: "登录 / 注册", style = TextStyle(fontSize = AppFonts.title * 1.2f, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
            HintText(user?.phone?.maskPhone() ?: "登录后同步车辆、订单与权益")
        }
        AppIcon(AppIcons.ARROW_RIGHT, tint = AppColors.textSecondary)
    }
}

/** 未登录时显示「–」，位置不变，登录后不跳动 */
@Composable
private fun AssetsCard(graph: AppGraph, uid: String?, unread: Int) {
    val assets = rememberResource(uid) { graph.user.userRepository.assets() }
    // 签到、下单、用券之后回到这里，数字要跟着变
    val visible = rememberPageVisible()
    var left by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (!visible) left = true
        else if (left) { left = false; assets.reload() }
    }
    val a = assets.value.takeIf { uid != null }
    val pages = listOf(Pages.POINTS, Pages.COUPONS, Pages.ORDERS, Pages.MESSAGE_CENTER)
    val items = listOf("积分" to a?.points, "优惠券" to a?.coupons?.toLong(), "订单" to a?.orders?.toLong(), "消息" to a?.let { unread.toLong() })
    AppCard {
        StatisticRow(items.size) { i -> Statistic(items[i].first, items[i].second?.toDouble(), Modifier.throttleClick { Router.push(pages[i]) }, size = AppFonts.title * 1.1f, align = Alignment.CenterHorizontally) }
    }
}
