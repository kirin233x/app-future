package com.carai.app.ui.common

import com.carai.app.core.i18n.tr
import com.carai.app.uikit.icons.AppIcons
import androidx.compose.runtime.Composable
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp

/** 业务页面常用的几种文字样式 */
@Composable
internal fun TitleText(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = TextStyle(fontSize = AppFonts.subtitle, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))

@Composable
internal fun BodyText(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) =
    Text(text, modifier, maxLines = maxLines, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.body, color = AppColors.textBody))

@Composable
internal fun HintText(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) =
    Text(text, modifier, maxLines = maxLines, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))

/** 未登录占位 */
@Composable
internal fun LoginPrompt(text: String, modifier: Modifier = Modifier) {
    EmptyView(text, modifier, icon = AppIcons.CAR) {
        AppButton(tr("登录 / 注册", "Sign in / Sign up"), Modifier.width(160.dp)) { Router.push(Pages.LOGIN) }
    }
}
