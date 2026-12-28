package com.carai.app.uikit.components.media

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.plainClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 选照片的一格：点右上角的圈选中，点画面看大图。
 * ```
 * MediaTile(photo.uri, order = selected.indexOf(photo) + 1, onToggle = { toggle(photo) }) { preview(photo) }
 * ```
 * @param order 第几个选的，0 = 没选
 * @param videoMs 视频时长，照片不传
 * @param enabled false = 数量已满，变暗；仍然可以点，由 [onToggle] 说明原因
 */
@Composable
fun MediaTile(url: String, order: Int, modifier: Modifier = Modifier, videoMs: Long? = null, enabled: Boolean = true, onToggle: () -> Unit, onClick: () -> Unit) {
    val time = videoMs?.let { videoTime(it.toInt()) }
    val name = if (time != null) i18n("ui_video_of", time) else i18n("ui_photo")
    val selected = order > 0
    Box(modifier.fillMaxWidth().aspectRatio(1f)) {
        AppImage(url, Modifier.fillMaxSize().a11y(name).plainClick(onClick = onClick))
        if (selected || !enabled) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (selected) 0.25f else 0.55f)))
        if (time != null) Row(
            Modifier.align(Alignment.BottomStart).padding(AppDimens.space1).clip(CircleShape).background(Scrim).padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            AppIcon(AppIcons.VIDEO, size = 12.dp, tint = Color.White)
            Text(time, color = Color.White, fontSize = AppFonts.tiny, maxLines = 1)
        }
        // 右上角一整块都能点，不用正好点中圈
        Box(Modifier.align(Alignment.TopEnd).a11y(i18n("ui_select_item", name), selected = selected).plainClick(onClick = onToggle).size(AppDimens.touchTarget).padding(6.dp), contentAlignment = Alignment.TopEnd) {
            Box(
                Modifier.size(24.dp).clip(CircleShape).background(if (selected) AppColors.brand else Color.Black.copy(alpha = 0.25f)).border(1.5.dp, if (selected) AppColors.brand else Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) { if (selected) Text("$order", color = AppColors.textOnBrand, fontSize = AppFonts.caption, maxLines = 1) }
        }
    }
}

private val Scrim = Color.Black.copy(alpha = 0.5f)
