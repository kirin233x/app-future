package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.carai.app.uikit.util.rememberSafeScope
import androidx.compose.runtime.setValue
import com.carai.app.core.platform.HapticType
import com.carai.app.ui.car.CarSideArt
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppTextField
import com.carai.app.uikit.components.Badge
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SegmentedControl
import com.carai.app.uikit.components.Statistic
import com.carai.app.uikit.components.StatisticRow
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.motion.BurstIcon
import com.carai.app.uikit.motion.ContentSwitch
import com.carai.app.uikit.motion.FlyLayer
import com.carai.app.uikit.motion.HoldButton
import com.carai.app.uikit.motion.PulseRings
import com.carai.app.uikit.motion.ResultMark
import com.carai.app.uikit.motion.Reveal
import com.carai.app.uikit.motion.RevealFrom
import com.carai.app.uikit.motion.RollingText
import com.carai.app.uikit.motion.WaveFill
import com.carai.app.uikit.motion.rememberFlyState
import com.carai.app.uikit.motion.rememberShake
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.MotionCurve
import com.carai.app.uikit.util.pressable
import com.carai.app.uikit.util.rememberNativeMotion
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 动效。规范（什么场景用哪个、时长曲线、性能规则）见 docs/guide/motion.md */
internal val motionDemos = DemoGroup("动效", listOf(
    ComponentDemo("motion_unlock", "解锁车辆", "HoldButton + PulseRings", AppIcons.KEY, "长按确认 → 下发中 → 车灯亮起，三段动画讲清楚当前到哪一步",
        code = "HoldButton(\"长按解锁\", icon = AppIcons.UNLOCK) { control(UNLOCK) }") { UnlockScene() },
    ComponentDemo("motion_charge", "充电中", "WaveFill + RollingText", AppIcons.BATTERY_CHARGING, "液面流动表示正在充，数字翻牌表示在变",
        code = "WaveFill(percent / 100f, Modifier.fillMaxSize(), running = charging)\nRollingText(\"\$percent\")") { ChargeScene() },
    ComponentDemo("motion_curve", "曲线与时长", "MotionCurve", AppIcons.CHART_LINE, "同一段位移，四条曲线的手感",
        code = "Box(rememberNativeMotion(on, MotionCurve.Bouncy).graphicsLayer { translationX = if (on) 200.dp.toPx() else 0f })") { CurveDemo() },
    ComponentDemo("motion_reveal", "依次入场", "Reveal", AppIcons.LAYERS, "首屏内容错开 40 毫秒出现，滚动出来的不再播",
        code = "val group = rememberRevealGroup()\nitemsIndexed(list) { i, item -> Reveal(index = i, group = group) { Card(item) } }") { RevealDemo() },
    ComponentDemo("motion_switch", "内容切换", "ContentSwitch", AppIcons.UNDO, "步骤、登录方式切换，按前进后退决定方向",
        code = "ContentSwitch(step, forward = step > last) { StepContent(it) }") { SwitchDemo() },
    ComponentDemo("motion_rolling", "翻牌数字", "RollingText", AppIcons.GAUGE, "每一位单独滚动，适合不断变化的数字",
        code = "RollingText(\"486\")") { RollingDemo() },
    ComponentDemo("motion_feedback", "操作反馈", "BurstIcon / Shake / ResultMark", AppIcons.HEART, "点赞迸发、出错抖动、成功对勾",
        code = "BurstIcon(liked)\nval shake = rememberShake(); Column(shake.modifier) { … }; shake.shake()\nResultMark(success = true)") { FeedbackDemo() },
    ComponentDemo("motion_fly", "飞入购物车", "FlyLayer", AppIcons.CART, "商品沿抛物线落进购物车，落地后数字再加一",
        code = "val fly = rememberFlyState()\nImage(Modifier.then(fly.anchor(\"item\")))\nFlyLayer(fly)\nscope.launch { fly.fly(\"item\", \"cart\") { Thumb() }; count++ }") { FlyDemo() },
    ComponentDemo("motion_pulse", "扩散光圈", "PulseRings / NativeLoop", AppIcons.RADAR, "搜索钥匙、寻车；系统执行的循环，不占用页面线程",
        code = "PulseRings(running = searching) { AppIcon(AppIcons.BLUETOOTH) }") { PulseDemo() },
) + motionSceneDemos + lottieDemos)

@Composable
private fun MotionNote(text: String) = Text(text, Modifier.padding(horizontal = 4.dp).padding(bottom = 16.dp), color = AppColors.textSecondary, fontSize = AppFonts.caption, lineHeight = 19.sp)

@Composable
private fun StatusText(text: String) = Text(text, color = AppColors.textSecondary, fontSize = AppFonts.caption)

private enum class UnlockStage { LOCKED, SENDING, DONE }

@Composable
private fun UnlockScene() {
    val scope = rememberSafeScope()
    var stage by remember { mutableStateOf(UnlockStage.LOCKED) }
    DemoSection("按住按钮不放") {
        Box(Modifier.fillMaxWidth().height(170.dp), contentAlignment = Alignment.Center) {
            PulseRings(running = stage == UnlockStage.SENDING, size = 84.dp)
            CarSideArt(Modifier.fillMaxWidth(), lightsOn = stage == UnlockStage.DONE)
        }
        Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) {
            ContentSwitch(stage) {
                when (it) {
                    UnlockStage.LOCKED -> StatusText("车辆已上锁")
                    UnlockStage.SENDING -> StatusText("正在下发指令…")
                    UnlockStage.DONE -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ResultMark(true, size = 28.dp)
                        Text("已解锁，请在 60 秒内上车", color = AppColors.textPrimary, fontSize = AppFonts.body)
                    }
                }
            }
        }
        if (stage == UnlockStage.DONE) AppButton("重新上锁", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { stage = UnlockStage.LOCKED }
        else HoldButton("长按解锁", icon = AppIcons.UNLOCK, loading = stage == UnlockStage.SENDING) {
            stage = UnlockStage.SENDING
            scope.launch { delay(1800); stage = UnlockStage.DONE; Kit.core.system.vibrate(HapticType.SUCCESS) }
        }
    }
    MotionNote("为什么这样设计：长按代替弹窗确认，少一步又防误触；光圈告诉用户指令还在路上；车灯和真车同时亮，确认是哪辆车。")
}

@Composable
private fun ChargeScene() {
    var percent by remember { mutableIntStateOf(46) }
    var charging by remember { mutableStateOf(true) }
    LaunchedEffect(charging) { while (charging && percent < 100) { delay(1500); percent++ } }
    DemoSection("快充中") {
        Box(Modifier.fillMaxWidth().padding(vertical = AppDimens.space3), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.width(44.dp).height(8.dp).background(AppColors.track, RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)))
                Box(
                    Modifier.size(150.dp, 210.dp).border(3.dp, AppColors.track, RoundedCornerShape(30.dp)).padding(7.dp).clip(RoundedCornerShape(23.dp)).background(AppColors.subtleBg),
                    contentAlignment = Alignment.Center,
                ) {
                    WaveFill(percent / 100f, Modifier.fillMaxSize(), running = charging)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RollingText(percent.toString(), size = AppFonts.display * 1.5f)
                        Text("%", color = AppColors.textPrimary, fontSize = AppFonts.title, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        StatisticRow(3) { i ->
            when (i) {
                0 -> Statistic("功率", if (charging) 118.0 else 0.0, unit = "kW", align = Alignment.CenterHorizontally)
                1 -> Statistic("剩余", (100 - percent) * 0.4, unit = "分钟", align = Alignment.CenterHorizontally)
                else -> Statistic("续航", percent * 6.2, unit = "km", align = Alignment.CenterHorizontally)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppButton(if (charging) "停止充电" else "继续充电", Modifier.weight(1f), variant = ButtonVariant.Secondary) { charging = !charging }
            AppButton("+10%", Modifier.weight(1f)) { percent = (percent + 10).coerceAtMost(100) }
        }
    }
    MotionNote("液面流动 = 正在充，静止 = 停了，不看文字也能分清。波浪由系统循环执行，长时间停留在这页也不费电。")
}

@Composable
private fun CurveDemo() {
    var played by remember { mutableStateOf(false) }
    val on = played
    DemoSection("点按钮对比") {
        listOf("Smooth 300ms" to MotionCurve.Smooth, "Bouncy 360ms" to MotionCurve.Bouncy, "Quick 150ms" to MotionCurve.Quick, "Linear 300ms" to MotionCurve.Linear).forEach { (name, curve) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.width(110.dp), color = AppColors.textBody, fontSize = AppFonts.caption)
                Box(Modifier.weight(1f).height(32.dp).background(AppColors.subtleBg, CircleShape)) {
                    Box(Modifier.fillMaxWidth().then(rememberNativeMotion(on, curve)).graphicsLayer { translationX = if (on) size.width - 32.dp.toPx() else 0f }) {
                        Box(Modifier.size(32.dp).background(AppColors.brand, CircleShape))
                    }
                }
            }
        }
        AppButton("播放", Modifier.fillMaxWidth()) { played = !played }
    }
    MotionNote("Smooth 是默认：进场、展开都用它。Bouncy 只给用户主动触发的小元素（选中、点赞）。Quick 给退场和按压。Linear 只给进度和循环。")
}

@Composable
private fun RevealDemo() {
    var round by remember { mutableIntStateOf(0) }
    var from by remember { mutableIntStateOf(0) }
    val options = listOf(RevealFrom.BOTTOM to "底部", RevealFrom.END to "右侧", RevealFrom.SCALE to "缩放", RevealFrom.FADE to "淡入")
    DemoSection("方向") {
        SegmentedControl(options.map { it.second }, from, Modifier.fillMaxWidth()) { from = it; round++ }
        key(round) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(5) { i ->
                    Reveal(index = i, from = options[from].first) {
                        Row(Modifier.fillMaxWidth().background(AppColors.subtleBg, RoundedCornerShape(12.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(36.dp).background(AppColors.brandSoft, CircleShape), contentAlignment = Alignment.Center) { AppIcon(AppIcons.CAR, size = 20.dp, tint = AppColors.brand) }
                            Text("第 ${i + 1} 项", color = AppColors.textBody, fontSize = AppFonts.body)
                        }
                    }
                }
            }
        }
        AppButton("重播", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { round++ }
    }
}

@Composable
private fun SwitchDemo() {
    var step by remember { mutableIntStateOf(0) }
    var forward by remember { mutableStateOf(true) }
    val steps = listOf("选择车型" to AppIcons.CAR, "填写资料" to AppIcons.EDIT, "提交成功" to AppIcons.SUCCESS)
    DemoSection("三步流程") {
        ContentSwitch(step, Modifier.fillMaxWidth(), forward) { i ->
            Column(Modifier.fillMaxWidth().background(AppColors.subtleBg, RoundedCornerShape(12.dp)).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppIcon(steps[i].second, size = 40.dp, tint = AppColors.brand)
                Text(steps[i].first, color = AppColors.textPrimary, fontSize = AppFonts.subtitle)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppButton("上一步", Modifier.weight(1f), enabled = step > 0, variant = ButtonVariant.Secondary) { forward = false; step-- }
            AppButton("下一步", Modifier.weight(1f), enabled = step < 2) { forward = true; step++ }
        }
    }
}

@Composable
private fun RollingDemo() {
    var value by remember { mutableIntStateOf(486) }
    DemoSection("续航") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            RollingText(value.toString(), size = AppFonts.display * 1.8f)
            Text(" km", color = AppColors.textSecondary, fontSize = AppFonts.title)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppButton("-7", Modifier.weight(1f), variant = ButtonVariant.Secondary) { value -= 7 }
            AppButton("+128", Modifier.weight(1f)) { value += 128 }
        }
    }
    DemoSection("带符号") { RollingText("¥${value * 13 / 10},${(value * 7 % 1000).toString().padStart(3, '0')}.00", size = AppFonts.title) }
}

@Composable
private fun FeedbackDemo() {
    val scope = rememberSafeScope()
    var liked by remember { mutableStateOf(false) }
    var starred by remember { mutableStateOf(false) }
    DemoSection("点赞 / 收藏") {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(56.dp, Alignment.CenterHorizontally)) {
            Box(Modifier.pressable(throttleMs = 0) { liked = !liked }.padding(8.dp)) { BurstIcon(liked, size = 34.dp) }
            Box(Modifier.pressable(throttleMs = 0) { starred = !starred }.padding(8.dp)) { BurstIcon(starred, icon = AppIcons.STAR, size = 34.dp, activeColor = AppColors.warning) }
        }
    }
    val shake = rememberShake()
    var code by remember { mutableStateOf("") }
    DemoSection("出错抖动") {
        AppTextField(code, { code = it }, "随便输入验证码", Modifier.fillMaxWidth().then(shake.modifier))
        AppButton("验证", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
            Kit.core.system.vibrate(HapticType.ERROR)
            scope.launch { shake.shake() }
        }
    }
    var round by remember { mutableIntStateOf(0) }
    DemoSection("结果标记") {
        key(round) { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) { ResultMark(true); ResultMark(false) } }
        AppButton("重播", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { round++ }
    }
}

@Composable
private fun FlyDemo() {
    val fly = rememberFlyState()
    val scope = rememberSafeScope()
    var count by remember { mutableIntStateOf(0) }
    var bump by remember { mutableStateOf(false) }
    val landed = bump
    DemoSection("点「加购」") {
        Box(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Box(fly.anchor("cart").then(rememberNativeMotion(landed, if (landed) MotionCurve.Quick else MotionCurve.Bouncy)).graphicsLayer { val s = if (landed) 1.25f else 1f; scaleX = s; scaleY = s }.padding(8.dp)) {
                        AppIcon(AppIcons.CART, size = 30.dp, tint = AppColors.textPrimary)
                        if (count > 0) Badge(count.toString(), Modifier.align(Alignment.TopEnd))
                    }
                }
                listOf("便携充电枪" to AppIcons.CHARGE, "车载冰箱" to AppIcons.SNOW, "行车记录仪" to AppIcons.CAMERA).forEach { (name, icon) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(fly.anchor(name).size(48.dp).background(AppColors.brandSoft, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { AppIcon(icon, tint = AppColors.brand) }
                        Text(name, Modifier.weight(1f), color = AppColors.textBody, fontSize = AppFonts.body)
                        AppButton("加购", size = ButtonSize.Small, pill = true) {
                            scope.launch {
                                fly.fly(name, "cart", size = 48.dp) {
                                    Box(Modifier.fillMaxSize().background(AppColors.brandSoft, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { AppIcon(icon, tint = AppColors.brand) }
                                }
                                count++
                                bump = true
                                delay(150)
                                bump = false
                            }
                        }
                    }
                }
            }
            Box(Modifier.matchParentSize()) { FlyLayer(fly) }
        }
    }
}

@Composable
private fun PulseDemo() {
    val overlay = LocalOverlay.current
    var searching by remember { mutableStateOf(true) }
    DemoSection("搜索蓝牙钥匙") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            PulseRings(running = searching) {
                Box(Modifier.pressable { searching = !searching; if (!searching) overlay.toast("已连接") }.size(72.dp).background(AppColors.brand, CircleShape), contentAlignment = Alignment.Center) {
                    AppIcon(AppIcons.BLUETOOTH, size = 32.dp, tint = AppColors.textOnBrand)
                }
            }
        }
        StatusText(if (searching) "正在搜索附近的车辆，点一下停止" else "已停止，点一下重新搜索")
    }
}
