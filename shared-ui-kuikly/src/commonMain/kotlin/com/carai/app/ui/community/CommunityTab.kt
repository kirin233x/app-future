package com.carai.app.ui.community

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.paging.Paginator
import com.carai.app.core.result.onFailure
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Formats
import com.carai.app.core.window.WindowInfo
import com.carai.app.domain.AppGraph
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.community.AuthorFollowChanged
import com.carai.app.domain.community.FeedChannel
import com.carai.app.domain.community.Post
import com.carai.app.domain.community.PostChanged
import com.carai.app.domain.community.PostDeleted
import com.carai.app.domain.community.PostPublished
import com.carai.app.domain.config.AppExperiments
import com.carai.app.domain.contract.AuthorBlocked
import com.carai.app.domain.router.AgreementRequired
import com.carai.app.domain.router.LoginRequired
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.LoginPrompt
import com.carai.app.ui.common.MainInsets
import com.carai.app.ui.common.MeAvatar
import com.carai.app.ui.common.rememberExperiment
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.Avatar
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.ImageGrid
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.LocalTabActive
import com.carai.app.uikit.components.OfflineBanner
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.PagingStaggeredGrid
import com.carai.app.uikit.components.SearchBar
import com.carai.app.uikit.components.SplitLayout
import com.carai.app.uikit.components.TabBarScrollEffect
import com.carai.app.uikit.components.TabPager
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.components.TagSize
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.motion.BurstIcon
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.exposure
import com.carai.app.uikit.util.pressable
import com.carai.app.uikit.util.rememberExposure
import com.carai.app.uikit.util.rememberRestored
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.throttleClick
import com.carai.app.uikit.util.touchTarget
import com.carai.app.uikit.window.LocalWindowInfo
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import com.tencent.kuikly.compose.foundation.pager.rememberPagerState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** 社区：推荐（瀑布流）/ 关注 / 资讯（列表） */
@Composable
internal fun CommunityTab(graph: AppGraph, insets: MainInsets) {
    val scope = rememberSafeScope()
    val overlay = LocalOverlay.current
    val session by graph.sessionManager.state.collectAsState()
    val uid = session?.user?.id
    // 切换账号后点赞、关注状态都变了，重建分页
    val feeds = remember(uid) {
        FeedChannel.entries.map { ch -> Paginator<Post>(scope, keyOf = { it.id }) { cursor, size -> graph.community.communityRepository.feed(ch, cursor, size) } }
    }
    LaunchedEffect(feeds) {
        graph.core.events.events<PostChanged>().collect { e -> feeds.forEach { f -> f.updateItem({ it.id == e.post.id }) { e.post } } }
    }
    LaunchedEffect(feeds) {
        graph.core.events.events<PostPublished>().collect { e -> feeds[FeedChannel.RECOMMEND.ordinal].let { f -> if (f.state.value.loaded) f.update { old -> listOf(e.post) + old } } }
    }
    PostRemovedEffect(graph, *feeds.toTypedArray())
    LaunchedEffect(feeds) {
        graph.core.events.events<AuthorFollowChanged>().collect { feeds[FeedChannel.FOLLOWING.ordinal].let { f -> if (f.state.value.loaded) f.refresh() } }
    }
    val onLike = rememberLikeAction(graph)
    val layout by rememberExperiment(graph, AppExperiments.COMMUNITY_LAYOUT)
    val padding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = insets.bottom.dp)

    // 宽屏：左边列表、右边详情。折叠起来时正在看的帖子用独立页面接着打开，不打断阅读
    val split = LocalWindowInfo.current.canSplit
    var openId by remember { mutableStateOf<String?>(null) }
    val active = LocalTabActive.current
    LaunchedEffect(split) {
        val id = openId
        // 停在别的 Tab 时折叠：只收起右栏，不能突然弹出一个页面
        if (!split && id != null) { openId = null; if (active.value) Router.push(Pages.POST_DETAIL, mapOf("id" to id)) }
    }
    val open: (Post) -> Unit = { if (split) openId = it.id else Router.push(Pages.POST_DETAIL, mapOf("id" to it.id)) }

    SplitLayout(false, Modifier.fillMaxSize(), ratio = 0.46f, twoPaneMinWidth = WindowInfo.SPLIT_MIN_WIDTH.dp, list = {
        Column(Modifier.fillMaxSize().background(AppColors.cardBg).padding(top = insets.top.dp)) {
            Row(Modifier.padding(start = 6.dp, end = 4.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                MeAvatar(graph, Modifier.padding(end = 4.dp))
                SearchBar("", {}, Modifier.weight(1f), placeholder = i18n("common_search_posts_and_topics"), onClick = { Router.push(Pages.SEARCH, mapOf("scene" to "community")) })
                AppIconButton(AppIcons.ADD, i18n("community_new_post")) { Router.push(Pages.POST_EDITOR) }
            }
            OfflineBanner(graph.community.communityRepository.feedStaleSince.collectAsState().value)
            var channelId by rememberRestored("community.channel")
            val pager = rememberPagerState(remember { FeedChannel.entries.indexOfFirst { it.id == channelId }.coerceAtLeast(0) }) { FeedChannel.entries.size }
            TabPager(FeedChannel.entries.map { it.title }, Modifier.weight(1f).background(AppColors.pageBg), state = pager, onPageChanged = { channelId = FeedChannel.entries[it].id }) { index ->
                val feed = feeds[index]
                val channel = FeedChannel.entries[index]
                if (channel == FeedChannel.FOLLOWING && session == null) {
                    LoginPrompt(i18n("community_following_login_hint"))
                    return@TabPager
                }
                LaunchedEffect(feed) { if (!feed.state.value.loaded) feed.refresh() }
                // 先取出来：报的是这一次画出来的方案，不是回调那一刻的
                val shown = layout
                val exposure = rememberExposure(feed, onSeen = if (channel != FeedChannel.RECOMMEND) null else { _ -> graph.experiments.exposed(shown) }) { ids ->
                    graph.core.tracker.exposure("post", mapOf("channel" to channel.id, "ids" to ids.joinToString(",")))
                }
                if (channel == FeedChannel.RECOMMEND && shown.variant == "grid") {
                    val grid = rememberLazyStaggeredGridState()
                    TabBarScrollEffect(grid)
                    PagingStaggeredGrid(feed, columns = 2, state = grid, key = { it.id }, contentPadding = padding, restoreKey = "community.${channel.id}", cover = { it.images.firstOrNull() }) { PostCard(it, Modifier.exposure(exposure, it.id, insets.bottom.dp), open) { onLike(it) } }
                } else {
                    val list = rememberLazyListState()
                    TabBarScrollEffect(list)
                    PagingList(feed, state = list, key = { it.id }, contentPadding = padding, verticalSpacing = 12.dp, restoreKey = "community.${channel.id}") { Box(Modifier.exposure(exposure, it.id, insets.bottom.dp)) { PostRow(it, graph, open) { onLike(it) } } }
                }
            }
        }
    }, detail = {
        val id = openId
        if (!split) return@SplitLayout
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxHeight().width(0.5.dp).background(AppColors.divider))
            if (id == null) Box(Modifier.fillMaxSize().background(AppColors.pageBg)) { EmptyView(i18n("community_pick_post"), icon = AppIcons.TAB_COMMUNITY) }
            // 右栏按自己的宽度排版
            else CompositionLocalProvider(LocalWindowInfo provides LocalWindowInfo.current.let { it.inset(left = it.widthDp * 0.46f) }) {
                PostDetail(graph, id, insets.top, insets.bottom - 16f, showBack = false, onClose = { openId = null })
            }
        }
    })
}

/** 帖子删除、作者被屏蔽后，从这些列表里移除 */
@Composable
internal fun PostRemovedEffect(graph: AppGraph, vararg lists: Paginator<Post>) {
    fun remove(match: (Post) -> Boolean) = lists.forEach { l -> if (l.state.value.loaded) l.update { old -> old.filterNot(match) } }
    LaunchedEffect(*lists) { graph.core.events.events<PostDeleted>().collect { e -> remove { it.id == e.id } } }
    LaunchedEffect(*lists) { graph.core.events.events<AuthorBlocked>().collect { e -> remove { it.author.id == e.authorId } } }
}

/** 点赞 / 取消；结果通过 [PostChanged] 事件同步到各个列表 */
@Composable
internal fun rememberLikeAction(graph: AppGraph): (Post) -> Unit {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope("like")
    return { post ->
        if (Router.ensure(LoginRequired, AgreementRequired(Agreements.COMMUNITY))) {
            scope.launch { graph.community.toggleLike(post).onFailure { overlay.showError(it) } }
        }
    }
}

/** 瀑布流卡片 */
@Composable
private fun PostCard(post: Post, modifier: Modifier, onOpen: (Post) -> Unit, onLike: () -> Unit) {
    Column(modifier.pressable { onOpen(post) }.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusBlock)).background(AppColors.cardBg)) {
        post.images.firstOrNull()?.let { AppImage(it, Modifier.fillMaxWidth().aspectRatio(1f)) }
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BodyText(post.content, maxLines = if (post.images.isEmpty()) 5 else 2)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(post.author.avatar, post.author.name, size = 20.dp)
                HintText(post.author.name, Modifier.weight(1f).padding(start = 6.dp), maxLines = 1)
                LikeButton(post, onLike)
            }
        }
    }
}

/** 列表样式 */
@Composable
internal fun PostRow(post: Post, graph: AppGraph, onOpen: (Post) -> Unit, openAuthor: Boolean = true, openTopic: Boolean = true, onLike: () -> Unit) {
    AppCard(onClick = { onOpen(post) }) { PostBody(post, graph, onLike, maxLines = 4, openAuthor = openAuthor, openTopic = openTopic) }
}

/** 作者 + 正文 + 九宫格 + 互动栏，列表与详情共用；[openAuthor] 点作者打开主页、[openTopic] 点话题打开话题页，已经在那个页面时关掉 */
@Composable
internal fun PostBody(post: Post, graph: AppGraph, onLike: () -> Unit, maxLines: Int = Int.MAX_VALUE, openAuthor: Boolean = true, openTopic: Boolean = true) {
    val overlay = LocalOverlay.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.weight(1f).let { m -> if (post.mine || !openAuthor) m else m.throttleClick { Router.push(Pages.AUTHOR, mapOf("id" to post.author.id)) } },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Avatar(post.author.avatar, post.author.name, size = 36.dp)
                Column {
                    BodyText(post.author.name, maxLines = 1)
                    HintText(DateTimes.relative(DateTimes.fromMillis(post.createdAtMillis), graph.clock.now()))
                }
            }
            if (post.author.badge.isNotEmpty()) Tag(post.author.badge)
        }
        BodyText(post.content, maxLines = maxLines)
        ImageGrid(post.images) { overlay.previewImages(post.images, it) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.weight(1f)) { if (post.topic.isNotEmpty()) Tag(
                    post.topic, icon = AppIcons.HASH, size = TagSize.MEDIUM, pill = true,
                    onClick = if (openTopic) ({ Router.push(Pages.TOPIC, mapOf("name" to post.topic)) }) else null,
                ) }
            AppIcon(AppIcons.COMMENT, size = 16.dp, tint = AppColors.textSecondary)
            HintText(" ${Formats.count(post.comments)}")
            LikeButton(post, onLike)
        }
    }
}

@Composable
private fun LikeButton(post: Post, onLike: () -> Unit) {
    val color = if (post.liked) AppColors.danger else AppColors.textSecondary
    Row(Modifier.a11y(if (post.likes > 0) i18n("community_like") else null, selected = post.liked).touchTarget { throttleClick(onClick = onLike) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        BurstIcon(post.liked)
        Text(Formats.count(post.likes, zero = i18n("community_like")), style = TextStyle(fontSize = AppFonts.caption, color = color))
    }
}
