package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.carai.app.core.time.DateTimes
import com.carai.app.uikit.i18n.AppFormats
import com.carai.app.uikit.i18n.UiStrings
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.style.TextOverflow

/**
 * 离线提示条：断网，或当前内容来自过时缓存时显示，否则不占空间。放在列表上方。
 * [staleSince]：缓存的保存时间（`CommunityRepository.feedStaleSince`），有值时带上「内容更新于 xx」。
 */
@Composable
fun OfflineBanner(staleSince: Long? = null, modifier: Modifier = Modifier) {
    val online by Kit.core.network.online.collectAsState()
    if (online && staleSince == null) return
    val s = UiStrings.current
    val since = staleSince?.let { AppFormats.current.relative(DateTimes.fromMillis(it), Kit.core.clock.now()) }
    val text = when {
        since == null -> s.offline
        online -> s.staleSince(since) // 网络恢复了，但屏幕上还是旧内容
        else -> s.offlineSince(since)
    }
    Box(
        modifier.fillMaxWidth().background(AppColors.subtleBg).padding(horizontal = AppDimens.pagePadding, vertical = AppDimens.space2),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
    }
}
