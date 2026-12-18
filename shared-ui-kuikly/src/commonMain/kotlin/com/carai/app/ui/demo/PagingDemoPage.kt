package com.carai.app.ui.demo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.carai.app.core.paging.PageSource
import com.carai.app.core.paging.Paginator
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.util.Formats
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppIcon
import com.carai.app.uikit.components.AppIcons
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.Avatar
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.PagingStaggeredGrid
import com.carai.app.uikit.components.TabPager
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.delay

private data class DemoPost(val id: Int, val title: String, val author: String, val likes: Int, val ratio: Float)

/** 假数据源：5 页后结束；第 3 页第一次请求失败，演示「加载失败，点击重试」。真实业务里是 repository 方法 */
private fun demoPostSource(): PageSource<DemoPost> {
    var failedOnce = false
    return PageSource.byPageNumber { page, size ->
        delay(600)
        when {
            page == 3 && !failedOnce -> { failedOnce = true; AppResult.Failure(AppError.Network("模拟网络错误")) }
            page > 5 -> AppResult.Success(emptyList())
            else -> AppResult.Success(
                List(size) { i ->
                    val id = (page - 1) * size + i
                    DemoPost(id, "第 $id 条：周末自驾去山里露营，续航完全够用", "车主${id % 7}", (id * 37) % 5000, listOf(0.75f, 1f, 1.33f)[id % 3])
                },
            )
        }
    }
}

/** 分页演示：TabPager + PagingList（下拉刷新 / 加载更多 / 失败重试）+ PagingStaggeredGrid（社区瀑布流） */
@Page(Pages.DEMO_PAGING)
internal class PagingDemoPage : AppPage() {
    @Composable
    override fun Content() {
        val scope = rememberCoroutineScope()
        val overlay = LocalOverlay.current
        val list = remember { Paginator(scope, pageSize = 10, keyOf = { it.id }, source = demoPostSource()) }
        val grid = remember { Paginator(scope, pageSize = 10, keyOf = { it.id }, source = demoPostSource()) }
        LaunchedEffect(Unit) { list.refresh(); grid.refresh() }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar("分页列表", topInset)
            TabPager(listOf("列表", "瀑布流"), Modifier.weight(1f)) { page ->
                if (page == 0) {
                    PagingList(
                        list,
                        key = { it.id },
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = (bottomInset + 12).dp),
                        verticalSpacing = 12.dp,
                    ) { post ->
                        AppCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Avatar(null, post.author, size = 32.dp)
                                Text(post.author, Modifier.weight(1f), style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
                                AppIcon(AppIcons.HEART_EMPTY, size = 14.dp, tint = AppColors.textSecondary)
                                Text(Formats.count(post.likes), style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textSecondary))
                            }
                            Text(post.title, style = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary))
                        }
                    }
                } else {
                    PagingStaggeredGrid(
                        grid,
                        key = { it.id },
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = (bottomInset + 12).dp),
                    ) { post ->
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(AppColors.cardBg)) {
                            AppImage("https://picsum.photos/seed/post${post.id}/400/${(400 * post.ratio).toInt()}", Modifier.fillMaxWidth().aspectRatio(1f / post.ratio))
                            Text(post.title, Modifier.padding(8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textPrimary))
                        }
                    }
                }
            }
        }
    }
}
