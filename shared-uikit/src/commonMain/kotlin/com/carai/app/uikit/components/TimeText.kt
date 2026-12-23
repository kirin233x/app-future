package com.carai.app.uikit.components

import com.carai.app.uikit.i18n.UiStrings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.carai.app.core.time.Countdown
import com.carai.app.core.time.DateTimes
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.luminance
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.TextUnit
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.delay

private fun nowMillis(): Long = if (Kit.isInstalled) Kit.core.clock.nowMillis() else 0L

/**
 * 倒计时剩余毫秒（已向上取整到 [stepMs]）。按截止时间计算，切后台回来不会走慢。
 * @param endAtMillis 截止时间戳；变化时重新开始
 */
@Composable
fun rememberCountdown(endAtMillis: Long, stepMs: Long = 1000, onFinish: () -> Unit = {}): Long {
    var remaining by remember(endAtMillis) { mutableStateOf(endAtMillis - nowMillis()) }
    val finish by rememberUpdatedState(onFinish)
    LaunchedEffect(endAtMillis, stepMs) {
        if (remaining <= 0) return@LaunchedEffect
        while (true) {
            remaining = endAtMillis - nowMillis()
            if (remaining <= 0) break
            delay(Countdown.nextTick(remaining, stepMs))
        }
        finish()
    }
    return Countdown.ceil(remaining, stepMs)
}

/**
 * 倒计时文字。
 * @param pattern d 天 H 时 m 分 s 秒 S 十分之一秒，见 [Countdown.format]
 * @param onFinish 到点回调一次；进页面时已经过期则不回调
 * ```
 * CountdownText(order.expireAt, pattern = "剩余 mm:ss") { reload() }
 * ```
 */
@Composable
fun CountdownText(
    endAtMillis: Long,
    modifier: Modifier = Modifier,
    pattern: String = "HH:mm:ss",
    color: Color = AppColors.textPrimary,
    size: TextUnit = AppFonts.body,
    weight: FontWeight = FontWeight.Medium,
    onFinish: () -> Unit = {},
) {
    val left = rememberCountdown(endAtMillis, if ('S' in pattern) 100 else 1000, onFinish)
    Text(Countdown.format(left, pattern), modifier, color = color, fontSize = size, fontWeight = weight, maxLines = 1)
}

/** 方块倒计时（限时活动）：天为 0 时自动隐藏天 */
@Composable
fun CountdownBlocks(endAtMillis: Long, modifier: Modifier = Modifier, color: Color = AppColors.danger, onFinish: () -> Unit = {}) {
    val left = rememberCountdown(endAtMillis, onFinish = onFinish)
    val p = Countdown.split(left)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (p.days > 0) {
            TimeBlock(p.days.toString(), color)
            Text(UiStrings.current.days, Modifier.padding(horizontal = AppDimens.space1), color = AppColors.textBody, fontSize = AppFonts.caption)
        }
        TimeBlock(p.hours.pad(), color); BlockColon(color)
        TimeBlock(p.minutes.pad(), color); BlockColon(color)
        TimeBlock(p.seconds.pad(), color)
    }
}

@Composable
private fun TimeBlock(text: String, color: Color) {
    Box(Modifier.height(22.dp).widthIn(min = 24.dp).clip(RoundedCornerShape(5.dp)).background(color).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
        // 深色模式下传入的底色可能很浅，字改用深色
        Text(text, color = if (color.luminance() > 0.6f) AppColors.pageBg else AppColors.textOnBrand, fontSize = AppFonts.caption, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** 冒号用两个点画：字体里的冒号偏下，和方块对不齐 */
@Composable
private fun BlockColon(color: Color) {
    Canvas(Modifier.size(10.dp, 22.dp)) {
        val r = 1.5.dp.toPx()
        drawCircle(color, r, Offset(size.width / 2, size.height / 2 - 4.dp.toPx()))
        drawCircle(color, r, Offset(size.width / 2, size.height / 2 + 4.dp.toPx()))
    }
}

private fun Int.pad() = toString().padStart(2, '0')

/** 秒表状态：开始 / 暂停 / 清零。用 [rememberStopwatch] 创建，[TimerText] 显示 */
@Stable
class Stopwatch internal constructor() {
    var running by mutableStateOf(false)
        private set
    var elapsedMs by mutableStateOf(0L)
        internal set
    private var base = 0L
    private var startedAt = 0L

    fun start() { if (!running) { startedAt = nowMillis(); running = true } }
    fun pause() { if (running) { tick(); base = elapsedMs; running = false } }
    fun reset() { base = 0; elapsedMs = 0; startedAt = nowMillis() }
    internal fun tick() { elapsedMs = base + nowMillis() - startedAt }
}

/** 秒表。[stepMs] 为刷新间隔，只显示到秒时用 1000 更省电 */
@Composable
fun rememberStopwatch(autoStart: Boolean = false, stepMs: Long = 100): Stopwatch {
    val watch = remember { Stopwatch() }
    LaunchedEffect(watch) { if (autoStart) watch.start() }
    LaunchedEffect(watch.running) { while (watch.running) { watch.tick(); delay(stepMs) } }
    return watch
}

/** 计时文字（充电时长、录音时长） */
@Composable
fun TimerText(elapsedMs: Long, modifier: Modifier = Modifier, pattern: String = "HH:mm:ss", color: Color = AppColors.textPrimary, size: TextUnit = AppFonts.body) {
    Text(Countdown.format(elapsedMs, pattern), modifier, color = color, fontSize = size, fontWeight = FontWeight.Medium, maxLines = 1)
}

/**
 * 实时时钟，到整秒 / 整分才刷新。
 * @param pattern 见 [DateTimes.format]，不含秒时每分钟刷新一次
 */
@Composable
fun TextClock(modifier: Modifier = Modifier, pattern: String = "HH:mm", color: Color = AppColors.textPrimary, size: TextUnit = AppFonts.body, weight: FontWeight = FontWeight.Medium) {
    var now by remember { mutableStateOf(nowMillis()) }
    val step = if ('s' in pattern) 1000L else 60_000L
    LaunchedEffect(step) {
        while (true) {
            now = nowMillis()
            delay(step - now % step)
        }
    }
    Text(DateTimes.formatMillis(now, pattern), modifier, color = color, fontSize = size, fontWeight = weight, maxLines = 1)
}
