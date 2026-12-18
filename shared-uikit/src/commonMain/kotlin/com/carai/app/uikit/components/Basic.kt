package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ColumnScope
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.foundation.text.BasicTextField
import com.tencent.kuikly.compose.foundation.text.maxLength
import com.tencent.kuikly.core.views.LengthLimitType
import com.tencent.kuikly.compose.material3.CircularProgressIndicator
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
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
                Text("‹", style = TextStyle(fontSize = AppFonts.title, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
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

/** 白底圆角卡片，可选标题 */
@Composable
fun AppCard(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (title != null) {
            Text(title, style = TextStyle(fontSize = AppFonts.subtitle, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
        }
        content()
    }
}

/** 主按钮。[loading] 时显示转圈并禁用点击 */
@Composable
fun AppButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    secondary: Boolean = false,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val active = enabled && !loading
    val bg = when {
        !active -> AppColors.disabled
        secondary -> AppColors.brandSoft
        danger -> AppColors.danger
        else -> AppColors.brand
    }
    val fg = if (secondary && active) AppColors.brand else AppColors.textOnBrand
    Row(
        modifier.height(AppDimens.buttonHeight).clip(RoundedCornerShape(AppDimens.radiusBlock)).background(bg)
            .throttleClick(enabled = active) { onClick() }.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(18.dp), color = fg, strokeWidth = 2.dp)
            Box(Modifier.width(8.dp))
        }
        Text(text, style = TextStyle(fontSize = AppFonts.body, color = fg, fontWeight = FontWeight.Medium))
    }
}

/** 单行输入框。长度限制用 Kuikly 的 maxLength Modifier（规范：不要在 onValueChange 里截断，会导致光标异常） */
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    maxLength: Int = Int.MAX_VALUE,
) {
    Box(
        modifier.height(AppDimens.buttonHeight).clip(RoundedCornerShape(AppDimens.radiusBlock))
            .background(AppColors.subtleBg).padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(placeholder, style = TextStyle(fontSize = AppFonts.body, color = AppColors.textSecondary))
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary),
            modifier = Modifier.fillMaxWidth().let { if (maxLength < Int.MAX_VALUE) it.maxLength(maxLength, LengthLimitType.CHARACTER) else it },
        )
    }
}

/** 分割线 */
@Composable
fun AppDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(0.5.dp).background(AppColors.divider))
}

/** 列表项：左标题、右值 + 箭头，点击可选 */
@Composable
fun ListItem(title: String, value: String = "", showArrow: Boolean = true, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().height(50.dp).let { if (onClick != null) it.throttleClick(onClick = onClick) else it },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f), style = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary))
        if (value.isNotEmpty()) Text(value, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
        if (showArrow && onClick != null) {
            Text("  ›", style = TextStyle(fontSize = AppFonts.subtitle, color = AppColors.textSecondary))
        }
    }
}

/** 左右两列的信息行 */
@Composable
fun InfoRow(label: String, value: String, valueColor: Color = AppColors.textBody) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.width(96.dp), style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
        Text(value, style = TextStyle(fontSize = AppFonts.caption, color = valueColor))
    }
}
