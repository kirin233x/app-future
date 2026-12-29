package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11yState
import com.carai.app.uikit.util.pressable
import com.tencent.kuikly.compose.animation.animateColorAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.RowScope
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.CircularProgressIndicator
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.semantics.clearAndSetSemantics
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * 圆形操作按钮（控车：锁车 / 车窗 / 空调 / 寻车）：图标 + 文字，图标用主题色，[active] 时实底反白，图标始终用线性，[loading] 显示转圈并禁止重复点击。
 * [label] 里没有写明开没开时要传 [state]，否则读屏只听得到名称，听不出高亮。
 */
@Composable
fun ActionButton(
    icon: IconData,
    label: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    loading: Boolean = false,
    enabled: Boolean = true,
    size: Dp = 56.dp,
    state: String? = null,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(if (active) AppColors.brand else AppColors.subtleBg, tween(AppMotion.NORMAL))
    val fg by animateColorAsState(if (active) AppColors.textOnBrand else AppColors.brand, tween(AppMotion.NORMAL))
    Column(
        modifier.alpha(if (enabled) 1f else DISABLED_ALPHA),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppDimens.space2),
    ) {
        Box(
            Modifier.a11yState(state, enabled, loading, label).pressable(enabled = enabled && !loading, scale = 0.92f, onClick = onClick).size(size).clip(CircleShape).background(bg).border(0.5.dp, if (active) bg else AppColors.divider, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (loading) CircularProgressIndicator(Modifier.size(size * 0.4f), color = fg, strokeWidth = 2.dp)
            else AppIcon(icon, size = size * 0.45f, tint = fg)
        }
        // 大字号时一行放不下「方向盘加热」，两行比截断好
        Text(label, Modifier.clearAndSetSemantics { }, maxLines = 2, style = textStyle(AppFonts.caption, AppColors.textBody).copy(textAlign = TextAlign.Center))
    }
}

/**
 * 倒计时按钮（获取验证码）。点击后调用 [onClick]，返回 true 才开始倒计时（请求失败返回 false 可立即重试）。
 * 与 [AppTextField] 并排时等高。
 */
@Composable
fun CountdownButton(
    modifier: Modifier = Modifier,
    seconds: Int = 60,
    text: String = i18n("ui_get_code"),
    enabled: Boolean = true,
    onClick: suspend () -> Boolean,
) {
    var remaining by remember { mutableStateOf(0) }
    var sending by remember { mutableStateOf(false) }
    var trigger by remember { mutableStateOf(0) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        sending = true
        val ok = try { onClick() } finally { sending = false }
        if (!ok) return@LaunchedEffect
        remaining = seconds
        while (remaining > 0) { delay(1000); remaining-- }
    }
    val active = enabled && remaining == 0 && !sending
    Box(
        modifier.pressable(enabled = active) { trigger++ }
            .height(AppDimens.buttonHeight).widthIn(min = 112.dp).clip(RoundedCornerShape(AppDimens.radiusBlock))
            .background(if (active) AppColors.brandSoft else AppColors.subtleBg)
            .padding(horizontal = AppDimens.space3),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            when { sending -> i18n("ui_sending"); remaining > 0 -> i18n("ui_resend_in", remaining); else -> text },
            maxLines = 1,
            style = textStyle(AppFonts.caption, if (active) AppColors.brand else AppColors.textSecondary, FontWeight.Medium),
        )
    }
}

/** 底部固定操作栏（商品详情「加购 / 购买」、发帖「发布」），自动避让底部安全区。多个按钮之间间距统一 12 */
@Composable
fun BottomActionBar(bottomInset: Float, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Column(modifier.fillMaxWidth().background(AppColors.cardBg)) {
        AppDivider()
        Row(
            Modifier.fillMaxWidth().padding(horizontal = AppDimens.pagePadding, vertical = AppDimens.space2),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.space3),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
        Box(Modifier.height(bottomInset.dp))
    }
}
