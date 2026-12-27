package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.GuideStep
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SplashScreen
import com.carai.app.uikit.components.guide
import com.carai.app.uikit.components.imagePopup
import com.carai.app.uikit.components.overlay.overlayAnchor
import com.carai.app.uikit.components.overlay.rememberOverlayAnchor
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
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
    ComponentDemo("guide", "新功能引导", "AppGuide", AppIcons.SPARKLE, "周围变暗，逐个介绍组件。每个账号只出现一次，组件不在屏幕里就跳过，见 guide.md。",
        code = "AppGuide(\"car.header\", ready = status != null, steps = listOf(GuideStep(anchor, \"助手\", \"可以直接说话控车\")))") { GuideDemo() },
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

@Composable
private fun GuideDemo() {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    val first = rememberOverlayAnchor()
    val second = rememberOverlayAnchor()
    val gone = rememberOverlayAnchor()
    DemoSection("第二步的组件不存在，自动跳过") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            AppIconButton(AppIcons.SCAN, "扫一扫", Modifier.overlayAnchor(first)) {}
            AppIconButton(AppIcons.SPARKLE, "助手", Modifier.overlayAnchor(second)) {}
        }
        AppButton("播放引导", Modifier.fillMaxWidth()) {
            val steps = listOf(GuideStep(first, "扫一扫", "扫充电桩、车机上的二维码"), GuideStep(gone, "不存在", ""), GuideStep(second, "助手", "可以直接说话控车"))
            scope.launch { if (overlay.guide(steps)) overlay.toast("看完了") }
        }
    }
}
