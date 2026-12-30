package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.ui.car.CarSideArt
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.LoadingSpinner
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SegmentedControl
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.motion.ContentSwitch
import com.carai.app.uikit.motion.NativeLoop
import com.carai.app.uikit.motion.RollingText
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.MotionCurve
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.pressable
import com.carai.app.uikit.util.rememberNativeMotion
import com.carai.app.uikit.util.rememberSafeScope
import com.tencent.kuikly.compose.animation.core.Animatable
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.gestures.Orientation
import com.tencent.kuikly.compose.foundation.gestures.draggable
import com.tencent.kuikly.compose.foundation.gestures.rememberDraggableState
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.layout.wrapContentWidth
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.StrokeCap
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 用现成动效拼出来的用车场景，可以直接抄进业务页面。基础动效见 MotionDemos.kt */
internal val motionSceneDemos = listOf(
    ComponentDemo("motion_drive", "行驶中", "NativeLoop", AppIcons.ROAD, "近处快、远处慢，几层循环平移叠出速度感",
        code = "key(speed) { NativeLoop(700, layer = { t -> translationX = -period.toPx() * (1 - t) }) { RoadDashes() } }") { DriveScene() },
    ComponentDemo("motion_air", "空调送风", "NativeLoop + RollingText", AppIcons.AC, "风扇转速跟着风量变，制热时变成橙色",
        code = "key(level) { NativeLoop(900, layer = { t -> rotationZ = 360f * t }) { Fan() } }") { AirScene() },
    ComponentDemo("motion_checkup", "车辆体检", "rememberNativeMotion + ContentSwitch", AppIcons.SHIELD, "扫描线走到哪、清单就勾到哪，进度看得见",
        code = "Box(Modifier.fillMaxSize().then(rememberNativeMotion(done)).graphicsLayer { translationX = size.width * done / total }) { ScanLine() }") { CheckupScene() },
    ComponentDemo("motion_flip", "翻转卡片", "rotationY", AppIcons.ID_CARD, "正面转到侧边再换背面，两段各 150 毫秒",
        code = "Box(rememberNativeMotion(back, if (back) MotionCurve.Accelerate.withDuration(150) else MotionCurve.Smooth.withDuration(150).delayed(150))\n    .graphicsLayer { rotationY = if (back) 90f else 0f }) { Front() }") { FlipDemo() },
    ComponentDemo("motion_fan_menu", "扇形菜单", "MotionCurve.delayed", AppIcons.ADD, "按钮依次弹出，收起时一起回去",
        code = "rememberNativeMotion(open, if (open) MotionCurve.Bouncy.delayed(i * 40) else MotionCurve.Quick)") { FanMenuDemo() },
    ComponentDemo("motion_card_stack", "滑动卡片堆", "Animatable + draggable", AppIcons.LAYERS, "跟手拖动，松手后飞走或弹回，下面一张顶上来",
        code = "val x = remember { Animatable(0f) }\nModifier.draggable(rememberDraggableState { scope.launch { x.snapTo(x.value + it) } }, Orientation.Horizontal, onDragStopped = { settle() })") { CardStackDemo() },
)

@Composable
private fun SceneNote(text: String) = Text(text, Modifier.padding(horizontal = 4.dp).padding(bottom = 16.dp), color = AppColors.textSecondary, fontSize = AppFonts.caption, lineHeight = 19.sp)

/** 画一条横向无限滚动的重复图案：多画一个周期，平移一个周期后与起点重合。车头朝左，所以景物向右退 */
@Composable
private fun ScrollingStrip(period: Dp, durationMs: Int, running: Boolean, modifier: Modifier, draw: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth().clipToBounds(), contentAlignment = Alignment.TopStart) {
        val stripWidth = maxWidth + period
        // 换速度要重新开始循环，所以用 key
        key(durationMs) {
            NativeLoop(durationMs, Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(stripWidth), running, layer = { t -> translationX = -period.toPx() * (1f - t) }) {
                draw(Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun DriveScene() {
    var gear by remember { mutableIntStateOf(1) }
    val speeds = listOf(0, 60, 120)
    val running = gear > 0
    val factor = if (gear == 2) 1 else 2
    DemoSection("切换车速") {
        val cloud = AppColors.track
        val road = AppColors.textHint
        Box(Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(12.dp)).background(AppColors.subtleBg)) {
            ScrollingStrip(CLOUD_PERIOD, 5000 * factor, running, Modifier.padding(top = 18.dp).height(36.dp)) { m ->
                Canvas(m) {
                    val period = CLOUD_PERIOD.toPx()
                    var x = 0f
                    while (x < size.width) {
                        drawOval(cloud, Offset(x + period * 0.1f, size.height * 0.45f), Size(period * 0.42f, size.height * 0.5f))
                        drawOval(cloud, Offset(x + period * 0.19f, 0f), Size(period * 0.2f, size.height * 0.8f))
                        x += period
                    }
                }
            }
            Box(Modifier.align(Alignment.Center).padding(top = 20.dp).widthIn(max = 250.dp).fillMaxWidth(0.76f)) {
                CarSideArt(Modifier.fillMaxWidth(), lightsOn = running)
                SpinningWheels(running, 450 * factor)
            }
            ScrollingStrip(DASH_PERIOD, 220 * factor, running, Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp).height(4.dp)) { m ->
                Canvas(m) {
                    val period = DASH_PERIOD.toPx()
                    var x = 0f
                    while (x < size.width) {
                        drawLine(road, Offset(x + 2.dp.toPx(), center.y), Offset(x + period * 0.55f, center.y), 3.dp.toPx(), StrokeCap.Round)
                        x += period
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            RollingText(speeds[gear].toString(), size = AppFonts.display)
            Text(" km/h", color = AppColors.textSecondary, fontSize = AppFonts.body)
        }
        SegmentedControl(listOf("停车", "市区", "高速"), gear, Modifier.fillMaxWidth()) { gear = it }
    }
    SceneNote("全部由系统循环执行，停车时循环也跟着停。一页只放一处这样的场景，不要当背景用。")
}

private val CLOUD_PERIOD = 180.dp
private val DASH_PERIOD = 56.dp

/** 盖在 CarSideArt 车轮上的轮辐，位置取自它的设计稿坐标（宽 320） */
@Composable
private fun SpinningWheels(running: Boolean, durationMs: Int) {
    val rim = AppColors.textSecondary
    val spoke = AppColors.cardBg
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val k = maxWidth / 320f
        listOf(68f, 254f).forEach { cx ->
            Box(Modifier.offset(x = k * (cx - 11f), y = k * (86f - 11f)).size(k * 22f)) {
                key(durationMs) {
                    NativeLoop(durationMs, running = running, layer = { t -> rotationZ = -360f * t }) {
                        Canvas(Modifier.size(k * 22f)) {
                            drawCircle(rim)
                            repeat(5) { i ->
                                val a = (i * 72 - 90) * PI.toFloat() / 180f
                                drawLine(spoke, center, Offset(center.x + cos(a) * size.width * 0.44f, center.y + sin(a) * size.width * 0.44f), size.width * 0.13f, StrokeCap.Round)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AirScene() {
    var temp by remember { mutableIntStateOf(22) }
    var level by remember { mutableIntStateOf(1) }
    val running = level > 0
    val color = if (temp <= 24) AppColors.brand else AppColors.warning
    val turn = listOf(1400, 1400, 800, 450)[level]
    DemoSection("调温度和风量") {
        Row(Modifier.fillMaxWidth().height(130.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(96.dp).background(color.copy(alpha = 0.12f), CircleShape), contentAlignment = Alignment.Center) {
                key(level) { NativeLoop(turn, running = running, layer = { t -> rotationZ = 360f * t }) { AppIcon(AppIcons.AC, size = 64.dp, tint = color) } }
            }
            Box(Modifier.weight(1f).height(96.dp).clipToBounds(), contentAlignment = Alignment.CenterStart) {
                if (running && !AppMotion.reduced) key(level) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        repeat(4) { i ->
                            // 从出风口飘出并淡掉，终点完全透明，重新开始时看不出跳变
                            NativeLoop(turn * 2, delayMs = i * turn / 4, curve = MotionCurve.Smooth, layer = { t -> translationX = 90.dp.toPx() * t; alpha = if (t == 0f) 0.7f else 0f }) {
                                Box(Modifier.padding(start = 10.dp).size(if (i % 2 == 0) 44.dp else 30.dp, 4.dp).background(color, CircleShape))
                            }
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                RollingText(temp.toString(), size = AppFonts.display * 1.4f)
                Text("℃", color = AppColors.textSecondary, fontSize = AppFonts.title)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppButton("降温", Modifier.weight(1f), enabled = temp > 16, variant = ButtonVariant.Secondary) { temp -= 2 }
            AppButton("升温", Modifier.weight(1f), enabled = temp < 30, variant = ButtonVariant.Secondary) { temp += 2 }
        }
        SegmentedControl(listOf("关", "小", "中", "大"), level, Modifier.fillMaxWidth()) { level = it }
    }
    SceneNote("不看数字也知道开没开、风多大、是冷是热。")
}

@Composable
private fun CheckupScene() {
    val items = listOf("动力电池" to AppIcons.BATTERY, "制动系统" to AppIcons.STEERING, "轮胎胎压" to AppIcons.TIRE, "灯光" to AppIcons.LIGHT)
    var round by remember { mutableIntStateOf(0) }
    var checked by remember { mutableIntStateOf(0) }
    LaunchedEffect(round) {
        checked = 0
        repeat(items.size) { delay(CHECK_MS.toLong()); checked = it + 1 }
    }
    val done = checked
    val finished = done == items.size
    val line = AppColors.brand
    DemoSection("逐项检查") {
        key(round) {
            Box(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 340.dp).fillMaxWidth().height(120.dp).clipToBounds(), contentAlignment = Alignment.Center) {
                CarSideArt(Modifier.fillMaxWidth(), lightsOn = finished)
                Box(Modifier.fillMaxSize().then(rememberNativeMotion(done, MotionCurve.Smooth.withDuration(CHECK_MS * 2 / 3))).graphicsLayer {
                    translationX = size.width * done / items.size
                    alpha = if (finished) 0f else 1f
                }) { Box(Modifier.width(3.dp).height(120.dp).background(line, CircleShape)) }
            }
        }
        items.forEachIndexed { i, (name, icon) ->
            Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppIcon(icon, tint = if (i <= done) AppColors.textBody else AppColors.textHint)
                Text(name, Modifier.weight(1f), color = if (i <= done) AppColors.textBody else AppColors.textHint, fontSize = AppFonts.body)
                ContentSwitch(when { i < done -> 2; i == done -> 1; else -> 0 }) {
                    when (it) {
                        2 -> AppIcon(AppIcons.SUCCESS, tint = AppColors.success)
                        1 -> LoadingSpinner(size = 20.dp)
                        else -> Box(Modifier.size(20.dp))
                    }
                }
            }
        }
        AppButton(if (finished) "重新体检" else "正在体检", Modifier.fillMaxWidth(), enabled = finished, variant = ButtonVariant.Secondary) { round++ }
    }
    SceneNote("把等待拆成看得见的几步，比一直转圈更让人放心。扫描线的位置要用真实进度，不要用假进度。")
}

private const val CHECK_MS = 900

@Composable
private fun FlipDemo() {
    var flipped by remember { mutableStateOf(false) }
    val back = flipped
    val leave = MotionCurve.Accelerate.withDuration(150)
    val arrive = MotionCurve.Smooth.withDuration(150).delayed(150)
    DemoSection("点卡片翻面") {
        Box(Modifier.fillMaxWidth().height(180.dp).pressable { flipped = !flipped }) {
            Box(Modifier.fillMaxSize().then(rememberNativeMotion(back, if (back) leave else arrive)).graphicsLayer { rotationY = if (back) 90f else 0f }) {
                Column(Modifier.fillMaxSize().background(AppColors.brand, RoundedCornerShape(20.dp)).padding(20.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    AppIcon(AppIcons.CROWN, size = 32.dp, tint = AppColors.textOnBrand)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("车主会员", color = AppColors.textOnBrand, fontSize = AppFonts.title, fontWeight = FontWeight.SemiBold)
                        Text("点一下查看权益", color = AppColors.textOnBrand, fontSize = AppFonts.caption)
                    }
                }
            }
            Box(Modifier.fillMaxSize().then(rememberNativeMotion(back, if (back) arrive else leave)).graphicsLayer { rotationY = if (back) 0f else -90f }) {
                Column(Modifier.fillMaxSize().background(AppColors.brandSoft, RoundedCornerShape(20.dp)).padding(20.dp), verticalArrangement = Arrangement.SpaceEvenly) {
                    listOf("每月 2 次免费洗车" to AppIcons.CAR, "充电服务费 8 折" to AppIcons.CHARGE, "道路救援不限次" to AppIcons.RESCUE).forEach { (text, icon) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppIcon(icon, tint = AppColors.brand)
                            Text(text, color = AppColors.textBody, fontSize = AppFonts.body)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FanMenuDemo() {
    val overlay = LocalOverlay.current
    var opened by remember { mutableStateOf(false) }
    val open = opened
    val actions = listOf("鸣笛寻车" to AppIcons.FIND_CAR, "开后备箱" to AppIcons.TRUNK, "打开空调" to AppIcons.AC, "关闭车窗" to AppIcons.WINDOW)
    DemoSection("点加号展开") {
        Box(Modifier.fillMaxWidth().height(190.dp), contentAlignment = Alignment.BottomCenter) {
            actions.forEachIndexed { i, (name, icon) ->
                // 从左到右平分半圆的中间一段
                val angle = (200f + 140f * i / (actions.size - 1)) * PI.toFloat() / 180f
                Box(
                    Modifier.padding(bottom = 4.dp).then(rememberNativeMotion(open, if (open) MotionCurve.Bouncy.delayed(i * 40) else MotionCurve.Quick)).graphicsLayer {
                        translationX = if (open) cos(angle) * 112.dp.toPx() else 0f
                        translationY = if (open) sin(angle) * 112.dp.toPx() else 0f
                        val s = if (open) 1f else 0.4f
                        scaleX = s; scaleY = s
                        alpha = if (open) 1f else 0f
                    },
                ) {
                    Box(Modifier.pressable(enabled = open) { opened = false; overlay.toast(name) }.a11y(name).size(48.dp).background(AppColors.brandSoft, CircleShape), contentAlignment = Alignment.Center) {
                        AppIcon(icon, tint = AppColors.brand)
                    }
                }
            }
            Box(Modifier.pressable(throttleMs = 0) { opened = !opened }.a11y(if (open) "收起" else "展开").size(56.dp).background(AppColors.brand, CircleShape), contentAlignment = Alignment.Center) {
                Box(rememberNativeMotion(open).graphicsLayer { rotationZ = if (open) 45f else 0f }) { AppIcon(AppIcons.ADD, size = 28.dp, tint = AppColors.textOnBrand) }
            }
        }
    }
}

@Composable
private fun CardStackDemo() {
    val cards = listOf("周末露营路线" to AppIcons.CAMP, "冬季用电攻略" to AppIcons.SNOW, "带宠物出行" to AppIcons.PET, "山路驾驶技巧" to AppIcons.ROUTE)
    val scope = rememberSafeScope()
    var top by remember { mutableIntStateOf(0) }
    val x = remember { Animatable(0f) }
    val threshold = with(LocalDensity.current) { 90.dp.toPx() }
    DemoSection("左右滑走") {
        BoxWithConstraints(Modifier.fillMaxWidth().height(210.dp)) {
            val exit = with(LocalDensity.current) { maxWidth.toPx() } * 1.2f
            val drag = rememberDraggableState { delta -> scope.launch { x.snapTo(x.value + delta) } }
            suspend fun settle(velocity: Float) {
                val away = abs(x.value) > threshold || abs(velocity) > 900f
                val target = if (!away) 0f else if ((if (abs(velocity) > 900f) velocity else x.value) > 0) exit else -exit
                if (AppMotion.reduced) x.snapTo(target) else x.animateTo(target, tween(AppMotion.NORMAL, easing = AppMotion.enter))
                // 此时下一张已经放大到位，换成最上层时画面不变
                if (away) { top++; x.snapTo(0f) }
            }
            for (depth in 2 downTo 0) {
                val n = top + depth
                key(n) {
                    val (title, icon) = cards[n % cards.size]
                    val base = Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(180.dp).graphicsLayer {
                        val moved = (abs(x.value) / threshold).coerceAtMost(1f)
                        val d = if (depth == 0) 0f else depth - moved
                        translationX = if (depth == 0) x.value else 0f
                        translationY = 12.dp.toPx() * d
                        rotationZ = if (depth == 0) x.value / exit * 14f else 0f
                        scaleX = 1f - 0.05f * d; scaleY = 1f - 0.05f * d
                    }
                    val gesture = if (depth == 0) Modifier.draggable(drag, Orientation.Horizontal, onDragStopped = { settle(it) }) else Modifier
                    Column(
                        base.then(gesture).background(if (n % 2 == 0) AppColors.brandSoft else AppColors.subtleBg, RoundedCornerShape(20.dp)).padding(20.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        AppIcon(icon, size = 40.dp, tint = AppColors.brand)
                        Text(title, color = AppColors.textPrimary, fontSize = AppFonts.title, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
    SceneNote("跟手的动画只能逐帧算，所以同时只画三张。滑不到位会弹回，避免误操作。")
}
