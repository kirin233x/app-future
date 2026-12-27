package com.carai.app.uikit.components

import com.tencent.kuikly.compose.animation.core.Animatable
import com.tencent.kuikly.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.components.overlay.CoversPage
import com.carai.app.uikit.components.overlay.blockTouches
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.BackHandler
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * 开屏页：全屏图片，几秒后自动淡出，随时可以跳过。盖在主页上面，主页在下面照常加载。
 * 图片要提前下载好传本地地址（`localImageUrl(path)`），联网加载会白屏。
 * @param onFinish 淡出结束（时间到、点跳过、按返回键），把它移出界面
 * @param onOpen 点「查看详情」，会先淡出再打开；null = 图片不能点
 * @param isAd 显示「广告」标识
 */
@Composable
fun SplashScreen(
    imageUrl: String,
    onFinish: () -> Unit,
    seconds: Int = 3,
    isAd: Boolean = false,
    contentDescription: String? = null,
    topInset: Float = 0f,
    bottomInset: Float = 0f,
    onSkip: () -> Unit = {},
    onOpen: (() -> Unit)? = null,
) {
    var left by remember { mutableIntStateOf(seconds.coerceAtLeast(1)) }
    var leaving by remember { mutableStateOf(false) }
    val alpha = remember { Animatable(1f) }
    val finish by rememberUpdatedState(onFinish)
    CoversPage()
    LaunchedEffect(Unit) {
        while (left > 0 && !leaving) { delay(1000); left-- }
        leaving = true
    }
    LaunchedEffect(leaving) {
        if (!leaving) return@LaunchedEffect
        alpha.animateTo(0f, tween(AppMotion.NORMAL, easing = AppMotion.exit))
        finish()
    }
    val skip = { if (!leaving) { onSkip(); leaving = true } }
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value }.background(AppColors.pageBg).blockTouches()) {
        AppImage(imageUrl, Modifier.fillMaxSize(), contentDescription = contentDescription, indicator = false, fadeIn = false)
        Pill(i18n("ui_skip_countdown", left.coerceAtLeast(1)), Modifier.align(Alignment.TopEnd).padding(top = (topInset + 12).dp, end = AppDimens.space4).throttleClick(onClick = skip))
        if (isAd) Pill(i18n("ui_ad"), Modifier.align(Alignment.TopStart).padding(top = (topInset + 12).dp, start = AppDimens.space4))
        if (onOpen != null) Pill(
            i18n("ui_splash_open"),
            Modifier.align(Alignment.BottomCenter).padding(bottom = (bottomInset + 48).dp).throttleClick { if (!leaving) { leaving = true; onOpen() } },
            large = true,
        )
    }
    BackHandler { skip() }
}

/** 压在图片上的半透明胶囊，图片颜色不可预知，所以固定黑底白字 */
@Composable
private fun Pill(text: String, modifier: Modifier, large: Boolean = false) {
    Box(
        modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.45f))
            .padding(horizontal = if (large) 28.dp else 14.dp, vertical = if (large) 14.dp else 7.dp),
    ) {
        Text(text, style = TextStyle(fontSize = if (large) AppFonts.subtitle else AppFonts.caption, color = Color.White, fontWeight = FontWeight.Medium))
    }
}
