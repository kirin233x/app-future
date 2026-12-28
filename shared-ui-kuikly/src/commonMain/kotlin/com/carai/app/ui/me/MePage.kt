package com.carai.app.ui.me

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.util.Formats
import com.carai.app.core.util.maskPhone
import com.carai.app.domain.AppGraph
import com.carai.app.domain.config.Flags
import com.carai.app.domain.session.User
import com.carai.app.domain.web.WebScenes
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.rememberScanner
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
import com.carai.app.uikit.components.NoticeBar
import com.carai.app.uikit.components.Statistic
import com.carai.app.uikit.components.StatisticRow
import com.carai.app.uikit.components.Text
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
import com.tencent.kuikly.compose.foundation.layout.Spacer
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 我的：账号 + 资产 + 常用功能 + 设置。从主页左上角的头像进来，没登录也能看 */
@Page(Pages.ME)
internal class MePage : AppPage() {
    @Composable
    override fun Content() = MeContent(graph, topInset, bottomInset)
}

@Composable
private fun MeContent(graph: AppGraph, topInset: Float, bottomInset: Float) {
    val session by graph.sessionManager.state.collectAsState()
    val openLink = rememberLinkOpener(WebScenes.ACTIVITY.id)
    val scan = rememberScanner(graph)
    val scanEnabled by remember { graph.remoteConfig.flow(Flags.SCAN) }.collectAsState(graph.remoteConfig[Flags.SCAN])
    val savedOnDevice by graph.sessionManager.savedOnDevice.collectAsState()
    val user = session?.user
    val unread by graph.messageApi.unread.collectAsState(graph.messageApi.unreadNow)
    LaunchedEffect(session?.loginId) { graph.messageApi.refreshUnread() }
    val list = rememberLazyListState()
    Box(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        Box(Modifier.fillMaxWidth().height(260.dp).background(Brush.verticalGradient(listOf(AppColors.brandSoft, AppColors.pageBg))))
        Column(Modifier.fillMaxSize()) {
            // 返回按钮固定在顶部，不跟着列表滚走
            Row(Modifier.fillMaxWidth().padding(top = topInset.dp).height(AppDimens.topBarHeight).padding(horizontal = AppDimens.space1), verticalAlignment = Alignment.CenterVertically) {
                AppIconButton(AppIcons.BACK, i18n("ui_back")) { Router.back() }
                Spacer(Modifier.weight(1f))
                if (scanEnabled) AppIconButton(AppIcons.SCAN, i18n("me_scan")) { scan() }
                BadgedBox(Formats.badge(unread), inset = 6.dp) { AppIconButton(AppIcons.BELL, i18n("common_messages")) { Router.push(Pages.MESSAGE_CENTER) } }
                AppIconButton(AppIcons.SETTINGS, i18n("me_settings")) { Router.push(Pages.SETTINGS) }
            }
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f),
                state = list,
                contentPadding = readablePadding(top = 4.dp, bottom = (bottomInset + 16).dp),
                verticalArrangement = Arrangement.spacedBy(AppDimens.gap),
            ) {
                item(key = "user") { UserHeader(user) }
                if (!savedOnDevice) item(key = "not_saved") { NoticeBar(i18n("me_session_not_saved"), scroll = false) }
                item(key = "assets") { AssetsCard(graph, user?.id, unread) }
                item(key = "entries") {
                    AppCard(i18n("me_shortcuts")) {
                        EntryGrid(
                            listOf(
                                EntryItem("garage", i18n("common_my_vehicles"), AppIcons.CAR), EntryItem("orders", i18n("common_my_orders"), AppIcons.ORDER),
                                EntryItem("posts", i18n("me_my_posts"), AppIcons.EDIT), EntryItem("favorites", i18n("me_favorites"), AppIcons.STAR),
                                EntryItem("booking", i18n("me_test_drive"), AppIcons.STEERING), EntryItem("charging", i18n("me_chargers"), AppIcons.CHARGING_STATION),
                                EntryItem("coupons", i18n("common_coupons"), AppIcons.COUPON), EntryItem("medals", i18n("common_badges"), AppIcons.MEDAL),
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
                        ListItem(i18n("common_following"), icon = AppIcons.HEART, onClick = { Router.push(Pages.FOLLOWING) })
                        ListItem(i18n("me_browsing_history"), icon = AppIcons.HISTORY, onClick = { Router.push(Pages.BROWSING) })
                        ListItem(i18n("common_addresses"), icon = AppIcons.LOCATION, onClick = { Router.push(Pages.ADDRESSES) })
                        ListItem(i18n("common_feedback"), icon = AppIcons.EDIT, onClick = { Router.push(Pages.FEEDBACK) })
                        ListItem(i18n("me_contact_support"), "4000000000", icon = AppIcons.HEADSET, onClick = { graph.core.system.dial("4000000000") })
                        ListItem(i18n("me_settings"), icon = AppIcons.SETTINGS, onClick = { Router.push(Pages.SETTINGS) })
                        // 开发阶段 release 包也显示；上架前改回只在 graph.config.debug 时显示（见 docs/HANDOFF.md）
                        ListItem(i18n("me_developer_toolbox"), i18n("me_toolbox_hint"), icon = AppIcons.WRENCH, onClick = { Router.push(Pages.TOOLBOX) })
                    }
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
            Text(user?.nickname ?: i18n("common_sign_in_sign_up"), style = TextStyle(fontSize = AppFonts.title * 1.2f, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
            HintText(user?.phone?.maskPhone() ?: i18n("me_login_hint"))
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
    val items = listOf(i18n("me_points") to a?.points, i18n("common_coupons") to a?.coupons?.toLong(), i18n("me_orders") to a?.orders?.toLong(), i18n("me_messages") to a?.let { unread.toLong() })
    AppCard {
        StatisticRow(items.size) { i -> Statistic(items[i].first, items[i].second?.toDouble(), Modifier.throttleClick { Router.push(pages[i]) }, size = AppFonts.title * 1.1f, align = Alignment.CenterHorizontally) }
    }
}
