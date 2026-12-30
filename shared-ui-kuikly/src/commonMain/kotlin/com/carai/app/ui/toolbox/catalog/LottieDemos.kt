package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.SegmentedControl
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.AppSlider
import com.carai.app.uikit.components.media.AppLottie
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp

internal val lottieDemos = listOf(
    ComponentDemo("lottie", "Lottie 动画", "AppLottie", AppIcons.SPARKLE, "播放设计师导出的 .json 动画，三端原生渲染",
        code = "AppLottie(\"lottie/charging.json\", Modifier.size(120.dp))\nAppLottie(\"lottie/success.json\", Modifier.size(96.dp), loop = false, onFinish = { Router.back() })") { LottieDemo() },
)

@Composable
private fun LottieDemo() {
    var playing by remember { mutableStateOf(true) }
    var speed by remember { mutableIntStateOf(1) }
    val speeds = listOf(0.5f, 1f, 2f)
    DemoSection("循环播放") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf("charging" to "充电中", "locating" to "定位中").forEach { (file, name) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    AppLottie("lottie/$file.json", Modifier.size(120.dp), playing = playing, speed = speeds[speed])
                    Text(name, color = AppColors.textSecondary, fontSize = AppFonts.caption)
                }
            }
        }
        SegmentedControl(listOf("0.5 倍", "1 倍", "2 倍"), speed, Modifier.fillMaxWidth()) { speed = it }
        AppButton(if (playing) "暂停" else "继续", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { playing = !playing }
    }

    var round by remember { mutableIntStateOf(0) }
    var finished by remember { mutableStateOf(false) }
    DemoSection("只播一次") {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            key(round) { AppLottie("lottie/success.json", Modifier.size(120.dp), loop = false, onFinish = { finished = true }) }
            Text(if (finished) "已播完" else "播放中", color = AppColors.textSecondary, fontSize = AppFonts.caption)
        }
        AppButton("重播", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { finished = false; round++ }
    }

    var progress by remember { mutableFloatStateOf(0.4f) }
    DemoSection("跟随滑块") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { AppLottie("lottie/success.json", Modifier.size(120.dp), loop = false, progress = progress) }
        AppSlider(progress, { progress = it }, Modifier.fillMaxWidth())
    }

    DemoSection("文件打不开") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            AppLottie("lottie/not_exist.json", Modifier.size(80.dp), fallback = {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { AppIcon(AppIcons.SUCCESS, size = 48.dp, tint = AppColors.success) }
            })
        }
    }
}
