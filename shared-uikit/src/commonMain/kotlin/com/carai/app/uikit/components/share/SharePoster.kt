package com.carai.app.uikit.components.share

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
import com.carai.app.core.share.ShareContent
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.graphics.QrCode
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp

// 海报会发到别处，不跟随深色模式
private val PAPER = Color.White
private val INK = Color(0xFF111318)
private val INK_LIGHT = Color(0xFF6B7280)

/**
 * 分享海报：图片 + 标题 + 说明 + 链接的二维码。一般不直接用，`overlay.share(link)` 的「生成海报」就是它。
 * 要做别的样式时，仿照它写一个组件，再用 `rememberSnapshotState` 存成图片。
 * ```
 * SharePoster(ShareContent.Link(url, title, description, imageUrl), Modifier.snapshotTarget(snapshot))
 * ```
 */
@Composable
fun SharePoster(link: ShareContent.Link, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(PAPER)) {
        if (link.imageUrl.isNotEmpty()) {
            AppImage(link.imageUrl, Modifier.fillMaxWidth().aspectRatio(4f / 3f), placeholder = Color(0xFFF3F4F6), fadeIn = false)
        }
        Row(
            Modifier.fillMaxWidth().padding(AppDimens.space4),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.space4), verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                Text(
                    link.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontSize = AppFonts.subtitle, lineHeight = AppFonts.subtitle * 1.4f, color = INK, fontWeight = FontWeight.SemiBold),
                )
                if (link.description.isNotEmpty()) Text(
                    link.description, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontSize = AppFonts.caption, lineHeight = AppFonts.caption * 1.5f, color = INK_LIGHT),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                QrCode(link.url, size = 84.dp, quietZone = 0)
                Text(i18n("ui_share_scan_hint"), style = TextStyle(fontSize = AppFonts.tiny, color = INK_LIGHT))
            }
        }
    }
}
