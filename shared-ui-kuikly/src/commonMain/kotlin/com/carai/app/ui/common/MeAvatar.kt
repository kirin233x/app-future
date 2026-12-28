package com.carai.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.carai.app.core.badge.BadgeValue
import com.carai.app.core.i18n.i18n
import com.carai.app.domain.AppBadges
import com.carai.app.domain.AppGraph
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.Avatar
import com.carai.app.uikit.components.BadgedBox
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp

/** 主页各 Tab 左上角的头像，点击打开「我的」。没登录时红点提示登录，登录后是未读数 */
@Composable
internal fun MeAvatar(graph: AppGraph, modifier: Modifier = Modifier) {
    val session by graph.sessionManager.state.collectAsState()
    val badge by remember { graph.badges.of(AppBadges.ME) }.collectAsState(BadgeValue())
    val user = session?.user
    val mark = badge.text ?: if (session == null) "" else null
    Box(
        modifier.size(AppDimens.touchTarget).a11y(i18n("main_me")).throttleClick { Router.push(Pages.ME) },
        contentAlignment = Alignment.Center,
    ) {
        BadgedBox(mark, inset = 4.dp) { Avatar(user?.avatar, user?.nickname.orEmpty(), size = 32.dp) }
    }
}
