package com.carai.app.uikit.components

import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import androidx.compose.runtime.Composable
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp

/** 顶部导航栏：自动避让状态栏；[showBack] 时点击返回关闭当前页 */
@Composable
fun AppTopBar(title: String, topInset: Float, showBack: Boolean = true, right: (@Composable () -> Unit)? = null) {
    Box(
        Modifier.fillMaxWidth().background(AppColors.cardBg)
            .padding(top = topInset.dp)
            .height(AppDimens.topBarHeight),
    ) {
        if (showBack) {
            Box(
                Modifier.align(Alignment.CenterStart).padding(start = 8.dp).size(40.dp).clickable { Router.back() },
                contentAlignment = Alignment.Center,
            ) {
                AppIcon(AppIcons.BACK, size = AppDimens.iconL)
            }
        }
        Text(
            title,
            modifier = Modifier.align(Alignment.Center),
            style = TextStyle(fontSize = AppFonts.subtitle, color = AppColors.textPrimary, fontWeight = FontWeight.Bold),
        )
        if (right != null) {
            Box(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)) { right() }
        }
    }
}
