package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.result.AppError
import com.carai.app.uikit.components.ExceptionType
import com.carai.app.uikit.components.ExceptionView
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LoadState
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.RetryRow
import com.carai.app.uikit.components.Skeleton
import com.carai.app.uikit.components.SkeletonAvatar
import com.carai.app.uikit.components.SkeletonCard
import com.carai.app.uikit.components.SkeletonList
import com.carai.app.uikit.components.SkeletonListItem
import com.carai.app.uikit.components.SkeletonText
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppDimens
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier

internal val skeletonDemo = ComponentDemo(
    "skeleton", "骨架屏", "Skeleton", AppIcons.TEXT, "首次加载时的占位，浅色扫光、深色呼吸。优先用预置，也能自由组合。",
    """
    StateView(state, onRetry = ::reload, loading = { SkeletonList(count = 5) }) { … }

    Skeleton { Column { SkeletonAvatar(); SkeletonText(lines = 3) } }
    """.trimIndent(),
) {
    DemoSection("列表 SkeletonList", plain = true) { SkeletonList(count = 2) }
    DemoSection("带图列表", plain = true) { SkeletonList(count = 2, avatar = false) }
    DemoSection("图文卡片 SkeletonCard", plain = true) { SkeletonCard() }
    DemoSection("自由组合") {
        Skeleton(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) { SkeletonAvatar(); SkeletonText(lines = 3); SkeletonListItem() }
        }
    }
}

internal val exceptionDemo = ComponentDemo(
    "exception", "加载、空、错误", "StateView", AppIcons.EMPTY, "全 App 统一的四种状态：加载中、无数据、无网络、加载失败。同一个版式，切换时图案和文字不跳。",
    """
    StateView(resource.loadState, onRetry = resource::reload) { … }      // 整页
    PagingList(paginator, emptyText = "还没有订单") { … }                   // 列表，已内置
    RetryRow { reload() }                                                 // 页面里的一小块
    """.trimIndent(),
) {
    val overlay = LocalOverlay.current
    var state by remember { mutableStateOf<LoadState>(LoadState.Loading) }
    DemoSection("StateView") {
        DemoButtons(
            "加载中" to { state = LoadState.Loading }, "空" to { state = LoadState.Empty("还没有订单") },
            "无网络" to { state = LoadState.Error(AppError.Network("timeout")) }, "加载失败" to { state = LoadState.Error(AppError.Unknown("服务器开小差了")) }, "内容" to { state = LoadState.Content },
        )
        StateView(state, onRetry = { state = LoadState.Loading }) { ListItem("内容已加载") }
    }
    DemoSection("一小块加载失败") { RetryRow(Modifier.fillMaxWidth()) { overlay.toast("重试") } }
    DemoSection("全部类型") {
        ExceptionType.values().forEach { type ->
            val action = type != ExceptionType.EMPTY && type != ExceptionType.NO_RESULT && type != ExceptionType.MAINTENANCE
            ExceptionView(type, actionText = if (action) "重试" else null, onAction = { overlay.toast("重试") })
        }
    }
}
