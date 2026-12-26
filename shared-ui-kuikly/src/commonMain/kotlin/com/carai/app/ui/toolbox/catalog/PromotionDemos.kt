package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SplashScreen
import com.carai.app.uikit.components.imagePopup
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.util.rememberSafeScope
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.launch

internal val promotionDemos = listOf(
    ComponentDemo("splash_screen", "开屏页", "SplashScreen", AppIcons.IMAGE, "全屏图片加倒计时，随时可以跳过。首页已接好，内容由后台下发，见 promotion.md。",
        code = "SplashScreen(localImageUrl(path), onFinish = { splash = null }, onOpen = { openLink(link) })") { SplashDemo() },
    ComponentDemo("image_popup", "活动弹窗", "overlay.imagePopup", AppIcons.GIFT, "一张竖图加关闭按钮，和确认框排队弹出。",
        code = "if (overlay.imagePopup(imageUrl)) openLink(link)") { ImagePopupDemo() },
)

@Composable
private fun SplashDemo() {
    val overlay = LocalOverlay.current
    var round by remember { mutableStateOf(0) }
    var showing by remember { mutableStateOf(false) }
    DemoSection("实际使用时盖住整个屏幕") {
        Box(Modifier.fillMaxWidth().height(420.dp)) {
            if (showing) SplashScreen(demoImages[round % demoImages.size], onFinish = { showing = false }, seconds = 5, isAd = true) { overlay.toast("打开活动") }
            else AppButton("播放", Modifier.fillMaxWidth()) { round++; showing = true }
        }
    }
}

@Composable
private fun ImagePopupDemo() {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    DemoSection("点图片或关闭") {
        AppButton("弹出", Modifier.fillMaxWidth()) {
            scope.launch { overlay.toast(if (overlay.imagePopup("https://picsum.photos/seed/popup1/900/1200", isAd = true)) "点了图片" else "关闭了") }
        }
    }
}
