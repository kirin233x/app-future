package com.carai.app.uikit.components.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.carai.app.core.log.Logger
import com.carai.app.uikit.components.LocalTabActive
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.extension.MakeKuiklyComposeNode
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.ui.Modifier

/**
 * 播放设计师导出的 Lottie 动画（After Effects + Bodymovin 的 .json），由三端原生播放，不占用页面线程。
 * 文件放仓库根目录的 `assets/lottie/`，三端共用。能用 `uikit.motion` 做的简单动效不要用它，见 docs/guide/motion.md。
 * ```
 * AppLottie("lottie/charging.json", Modifier.size(120.dp))
 * AppLottie("lottie/success.json", Modifier.size(96.dp), loop = false, onFinish = { Router.back() })
 * ```
 * App 在后台、所在 Tab 没选中时自动暂停，回来接着播。减弱动效时不播，停在 [stillProgress] 那一帧，不循环的照常回调 [onFinish]。
 * [playing] 从 false 改回 true：没播完的接着播，播完的从头播。随时从头重播：外面包一层 `key(次数) { AppLottie(..) }`。
 * @param source 安装包里的 `lottie/xxx.json`，或下载到本地的绝对路径。不支持网址，也不支持 .lottie 压缩包
 * @param modifier 必须有明确的宽高，画面按比例完整显示并居中
 * @param speed 播放速度，要大于 0
 * @param progress 0..1，由外部控制停在哪一帧（跟随下拉、滑块），传了就不自动播放
 * @param stillProgress 减弱动效时显示哪一帧，选一帧看得懂的
 * @param onFinish 不循环时播完回调
 * @param fallback 文件打不开时显示的内容，默认留空（失败会写日志）
 */
@Composable
fun AppLottie(
    source: String,
    modifier: Modifier = Modifier,
    loop: Boolean = true,
    playing: Boolean = true,
    speed: Float = 1f,
    progress: Float? = null,
    stillProgress: Float = if (loop) 0f else 1f,
    onFinish: () -> Unit = {},
    fallback: @Composable () -> Unit = {},
) {
    val finish by rememberUpdatedState(onFinish)
    val foreground by Kit.core.lifecycle.foreground.collectAsState()
    val reduced = AppMotion.reduced
    val frame = progress?.coerceIn(0f, 1f) ?: if (reduced) stillProgress.coerceIn(0f, 1f) else NOT_FIXED
    key(source) {
        var failed by remember { mutableStateOf(false) }
        // 播完就不再要求播放，否则切到后台再回来会重播一遍
        var done by remember { mutableStateOf(false) }
        LaunchedEffect(playing, loop) { if (!playing || loop) done = false }
        val active = playing && !done && frame < 0f && foreground && LocalTabActive.current.value
        // 减弱动效时没有播放过程，直接算播完，否则等着它跳转的页面会卡住
        LaunchedEffect(reduced, playing, loop, progress == null) { if (reduced && playing && !loop && progress == null) finish() }
        if (failed) Box(modifier) { fallback() }
        else MakeKuiklyComposeNode<LottieNativeView>(
            { LottieNativeView() },
            modifier,
            viewInit = {
                getViewEvent().run {
                    on("onFinish") { done = true; finish() }
                    on("onError") {
                        log.w("动画打不开：$source ${it.optString("message")}")
                        failed = true
                    }
                }
            },
            viewUpdate = { v ->
                v.getViewAttr().run {
                    loop(loop)
                    speed(speed)
                    progress(frame)
                    playing(active)
                    source(source)
                }
            },
        )
    }
}

private const val NOT_FIXED = -1f
private val log = Logger("Lottie")
