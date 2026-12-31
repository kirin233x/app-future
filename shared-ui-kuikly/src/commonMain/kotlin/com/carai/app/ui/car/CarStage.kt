package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.carai.app.core.i18n.i18n
import com.carai.app.core.scene3d.SceneCamera
import com.carai.app.core.scene3d.SceneMove
import com.carai.app.core.scene3d.SceneStyle
import com.carai.app.core.scene3d.SceneTexture
import com.carai.app.domain.vehicle.livery.CarModel
import com.carai.app.uikit.components.AppSpinner
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.media.AnchorPoint
import com.carai.app.uikit.components.media.Scene3D
import com.carai.app.uikit.components.media.Scene3DState
import com.carai.app.uikit.components.media.rememberScene3DState
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** 现在所有车共用这一台示例车模，上线前换成自己的车型 */
internal const val CAR_MODEL = "scene3d/demo_car"

private const val CAR_COLOR = "#1F5FBF"

/** 车模和它的清单，由 [rememberCarScene] 创建 */
internal class CarScene(val view: Scene3DState, val model: CarModel?) {
    /** 这台设备显示不了 3D，或车模文件有问题：换成 [VehicleArt] */
    val broken: Boolean get() = view.error != null || (view.manifest != null && model == null)
}

@Composable
internal fun rememberCarScene(): CarScene {
    val view = rememberScene3DState()
    val model = remember(view.manifest) { view.manifest?.let(CarModel::parse) }
    return remember(view, model) { CarScene(view, model) }
}

/**
 * 换车时前一辆往前开走，新的一辆以默认角度从后面开进来；用户之前转到的角度不带过去。
 * 系统开了「减少动效」时直接回到默认角度
 */
@Composable
private fun rememberDrive(vin: String, home: SceneCamera, scene: Scene3DState, loaded: Boolean): Pair<SceneCamera, SceneMove?> {
    var camera by remember(home) { mutableStateOf(home) }
    var move by remember { mutableStateOf<SceneMove?>(null) }
    var shown by remember { mutableStateOf(vin) }
    LaunchedEffect(vin) {
        if (vin == shown || !loaded) { shown = vin; return@LaunchedEffect }
        shown = vin
        if (!AppMotion.reduced) {
            // 转到侧前方再开走：正对车头时不会冲着镜头开过来
            camera = home.copy(yaw = home.yaw + LEAVE_TURN)
            move = SceneMove(to = listOf(0f, 0f, LEAVE_METERS), seconds = LEAVE_MS / 1000f, speedUp = true)
            delay(LEAVE_MS)
            // 手机卡的时候画面比计时慢，等它真的开走；手指按着画面时不会停，最多再等一会儿
            withTimeoutOrNull(LEAVE_WAIT_MS) { snapshotFlow { scene.moving }.first { !it } }
            move = SceneMove(from = listOf(0f, 0f, -ENTER_METERS), seconds = ENTER_SECONDS)
        }
        camera = home.copy(jump = !camera.jump || !AppMotion.reduced)
    }
    return camera to move
}

private const val LEAVE_TURN = 14f
private const val LEAVE_METERS = 10f
private const val LEAVE_MS = 700L
private const val LEAVE_WAIT_MS = 800L
private const val ENTER_METERS = 13f
private const val ENTER_SECONDS = 1f

/**
 * 页面上的 3D 车，天空盒背景跟随深浅色。
 * @param vin 现在是哪辆，换了会播开走、开进来的动画
 * @param open 开着的部件
 */
@Composable
internal fun CarStage(vin: String, scene: CarScene, open: Set<String>, yaw: Float, distance: Float, modifier: Modifier = Modifier) {
    val model = scene.model
    val shown by animateFloatAsState(if (model == null) 0f else 1f, tween(AppMotion.SLOW))
    val home = remember(model, yaw, distance) { SceneCamera(model?.target ?: listOf(0f, 0.5f, 0.2f), yaw = yaw, distance = distance) }
    val (camera, move) = rememberDrive(vin, home, scene.view, model != null)
    Scene3D(
        CAR_MODEL, SceneStyle(if (AppColors.isDark) "scene3d/env/night" else "scene3d/env/bright"), modifier.alpha(shown), scene.view,
        camera = camera,
        move = move,
        rotations = remember(model, open) { model?.rotations(open).orEmpty() },
        texture = remember(model) { model?.let { SceneTexture(it.paint.material, it.paint.textureSize, CAR_COLOR) } },
        anchors = model?.anchors.orEmpty(),
    )
}

/**
 * 车上的一条说明：[spots] 是能指向的标签点，用第一个看得到的（左右车门各一个，转到哪边指哪边）。
 * @param title 是什么、现在怎么样；[action] 点了会做什么
 */
internal class CarCallout(val spots: List<String>, val title: String, val action: String, val busy: Boolean = false, val onClick: () -> Unit)

/**
 * 竖线从部件拉到车的上方，文字在顶上排成一行，不压在车身上。挨得太近时文字往两边让，线拐个弯跟过去。
 * 转动时淡出，停下后在新位置出现。
 * @param onPhoto 背景是图片时，文字加底色
 * @param top 文字不能高过这里（顶栏的高度）
 */
@Composable
internal fun CarCallouts(scene: Scene3DState, items: List<CarCallout>, modifier: Modifier = Modifier, onPhoto: Boolean = false, top: Dp = 0.dp) {
    val alpha by animateFloatAsState(if (scene.moving) 0f else 1f, tween(AppMotion.FAST))
    val shown = items.mapNotNull { item -> item.spots.firstNotNullOfOrNull { id -> scene.anchors[id]?.takeIf { it.visible } }?.let { item to it } }
        .sortedBy { (_, at) -> at.x }
    if (shown.isEmpty()) return
    val line = if (onPhoto) AppColors.floatBg else AppColors.textHint
    Layout(
        content = {
            shown.forEach { (item, _) -> CalloutText(item, onPhoto) { if (!scene.moving) item.onClick() } }
            // 每条线：从部件往上、横着拐过去、再往上接到文字，加上部件上的圆点。不用拐的只有第一段
            repeat(shown.size) {
                repeat(3) { Box(Modifier.background(line)) }
                Box(Modifier.clip(CircleShape).background(line))
            }
        },
        modifier = modifier.fillMaxSize().alpha(alpha),
    ) { measurables, constraints ->
        val gap = GAP.dp.roundToPx()
        val total = constraints.maxWidth
        val widest = (total - gap * (shown.size + 1)) / shown.size
        val texts = measurables.take(shown.size).map { it.measure(Constraints(maxWidth = widest)) }
        val xs = shown.map { (_, at) -> at.x.dp.roundToPx() }
        val lefts = spreadLabels(xs, texts.map { it.width }, gap, total)
        val bottom = labelBottom(shown.map { it.second }).dp.roundToPx().coerceAtLeast(top.roundToPx() + texts.maxOf { it.height })
        val stroke = 1.dp.roundToPx()
        val dot = DOT.dp.roundToPx()
        // 竖线尽量直着上去，够不到文字的才拐
        val ends = xs.indices.map { i ->
            val inset = min(EDGE.dp.roundToPx(), texts[i].width / 2)
            xs[i].coerceIn(lefts[i] + inset, lefts[i] + texts[i].width - inset)
        }
        val levels = turnLevels(xs.indices.map { ends[it] - xs[it] })
        val lines = shown.indices.map { i ->
            val (x, end) = xs[i] to ends[i]
            val y = shown[i].second.y.dp.roundToPx()
            val turn = bottom + (TURN * (levels[i] + 1)).dp.roundToPx()
            val straight = end == x
            val top = if (straight) bottom else turn
            val parts = measurables.subList(shown.size + i * 4, shown.size + i * 4 + 4)
            listOf(
                parts[0].measure(Constraints.fixed(stroke, max(0, y - top))) to (x to top),
                parts[1].measure(Constraints.fixed(if (straight) 0 else abs(end - x) + stroke, stroke)) to (min(x, end) to turn),
                parts[2].measure(Constraints.fixed(stroke, if (straight) 0 else turn - bottom)) to (end to bottom),
                parts[3].measure(Constraints.fixed(dot, dot)) to (x - dot / 2 to y - dot / 2),
            )
        }
        layout(total, constraints.maxHeight) {
            lines.flatten().forEach { (box, at) -> box.place(at.first, at.second) }
            texts.forEachIndexed { i, text -> text.place(lefts[i], bottom - text.height) }
        }
    }
}

@Composable
private fun CalloutText(item: CarCallout, onPhoto: Boolean, onClick: () -> Unit) {
    val box = if (onPhoto) Modifier.clip(RoundedCornerShape(10.dp)).background(AppColors.floatBg) else Modifier
    Column(
        box.a11y(state = if (item.busy) i18n("ui_busy") else null).throttleClick(enabled = !item.busy, onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
        Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally,
    ) {
        Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
        Box(Modifier.height(20.dp * AppFonts.scale), Alignment.Center) {
            if (item.busy) AppSpinner(size = 14.dp, color = AppColors.brand)
            else Text(item.action, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.body, color = AppColors.brand, fontWeight = FontWeight.SemiBold))
        }
    }
}

/** 文字底边（dp）：比最高的部件再高一截 */
private fun labelBottom(points: List<AnchorPoint>): Float = points.minOf { it.y } - RISE

/**
 * 从左到右排开，尽量对准各自的 [xs]，互相至少隔 [gap]，不超出 [total]。返回每个的左边。
 * 从左往右挤一遍、从右往左挤一遍，取中间，文字就不会都偏向一边。
 */
private fun spreadLabels(xs: List<Int>, widths: List<Int>, gap: Int, total: Int): List<Int> {
    val wish = xs.indices.map { (xs[it] - widths[it] / 2).coerceIn(0, max(0, total - widths[it])) }
    fun toRight(from: List<Int>) = from.toMutableList().also { for (i in 1 until it.size) it[i] = max(it[i], it[i - 1] + widths[i - 1] + gap) }
    fun toLeft(from: List<Int>) = from.toMutableList().also {
        it[it.lastIndex] = min(it.last(), total - widths.last())
        for (i in it.lastIndex - 1 downTo 0) it[i] = min(it[i], it[i + 1] - gap - widths[i])
    }
    val right = toLeft(toRight(wish))
    val left = toRight(toLeft(wish).also { it[0] = max(0, it[0]) })
    return right.indices.map { (right[it] + left[it]) / 2 }
}

/** 相邻的几条往同一边拐时，横线错开几层：先拐的让在下面，线就不会相交，也不会连成一条。[shifts] 是各自往右拐多少，负数往左 */
private fun turnLevels(shifts: List<Int>): List<Int> {
    val levels = IntArray(shifts.size)
    for (i in 1 until shifts.size) if (shifts[i] > 0 && shifts[i - 1] > 0) levels[i] = levels[i - 1] + 1
    for (i in shifts.size - 2 downTo 0) if (shifts[i] < 0 && shifts[i + 1] < 0) levels[i] = levels[i + 1] + 1
    return levels.toList()
}

private const val GAP = 6
private const val RISE = 36f
private const val TURN = 7
private const val DOT = 6
private const val EDGE = 18
