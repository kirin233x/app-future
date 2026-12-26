package com.carai.app.ui.community

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.tr
import com.carai.app.core.paging.Paginator
import com.carai.app.core.util.Formats
import com.carai.app.domain.community.AuthorFollowChanged
import com.carai.app.domain.community.AuthorProfile
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.Avatar
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 我的关注。取消关注后先留在列表里，点错了可以马上关注回来，下次进来才消失 */
@Page(Pages.FOLLOWING)
internal class FollowingPage : AppPage() {
    @Composable
    override fun Content() {
        val scope = rememberSafeScope()
        val list = remember { Paginator<AuthorProfile>(scope, keyOf = { it.author.id }) { cursor, size -> graph.community.authorRepository.following(cursor, size) } }
        LaunchedEffect(Unit) { list.refresh() }
        LaunchedEffect(Unit) {
            graph.core.events.events<AuthorFollowChanged>().collect { e -> list.updateItem({ it.author.id == e.authorId }) { it.copy(followed = e.followed) } }
        }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("我的关注", "Following"), topInset)
            PagingList(
                list, Modifier.weight(1f), key = { it.author.id }, contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp),
                verticalSpacing = 12.dp, emptyText = tr("还没有关注的人", "You aren't following anyone yet"),
            ) { p ->
                AppCard(onClick = { Router.push(Pages.AUTHOR, mapOf("id" to p.author.id)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                        Avatar(p.author.avatar, p.author.name)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                            BodyText(p.author.name)
                            HintText(tr("${Formats.count(p.posts)} 动态 · ${Formats.count(p.followers)} 粉丝", "${Formats.count(p.posts)} posts · ${Formats.count(p.followers)} followers"), maxLines = 1)
                        }
                        FollowButton(graph, p)
                    }
                }
            }
        }
    }
}
