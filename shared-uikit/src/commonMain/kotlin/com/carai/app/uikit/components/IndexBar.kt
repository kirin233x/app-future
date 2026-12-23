package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.carai.app.core.platform.HapticType
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.gestures.awaitEachGesture
import com.tencent.kuikly.compose.foundation.gestures.awaitFirstDown
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.IntOffset
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import kotlin.math.roundToInt

private val LetterHeight = 18.dp

/**
 * 字母索引栏（城市、品牌、通讯录），叠在列表右侧。按住滑动时跟手选择，旁边弹出放大的字母，每换一个字母轻震一下。
 * @param current 列表当前所在的字母
 * ```
 * IndexBar(letters, current, Modifier.align(Alignment.CenterEnd)) { scope.launch { list.scrollToItem(indexOf(it)) } }
 * ```
 */
@Composable
fun IndexBar(letters: List<String>, current: String?, modifier: Modifier = Modifier, onSelect: (String) -> Unit) {
    var touching by remember { mutableStateOf<Int?>(null) }
    // 松手后气泡淡出期间仍显示最后一个字母
    var bubble by remember { mutableStateOf(0) }
    val select by rememberUpdatedState(onSelect)
    val show = animateFloatAsState(if (touching != null) 1f else 0f, tween(AppMotion.FAST))
    Row(modifier) {
        Box(Modifier.width(56.dp)) {
            Box(
                Modifier.offset { IntOffset(0, ((bubble + 0.5f) * LetterHeight.toPx() - 24.dp.toPx()).roundToInt()) }.size(48.dp)
                    .graphicsLayer { alpha = show.value; scaleX = 0.7f + 0.3f * show.value; scaleY = scaleX }
                    .background(AppColors.brand, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 24.dp, bottomEnd = 6.dp)),
                contentAlignment = Alignment.Center,
            ) { Text(letters.getOrElse(bubble) { "" }, style = TextStyle(fontSize = AppFonts.title, color = AppColors.textOnBrand, fontWeight = FontWeight.Bold)) }
        }
        Column(
            Modifier.width(28.dp).pointerInput(letters) {
                fun pick(y: Float) {
                    val i = (y / LetterHeight.toPx()).toInt().coerceIn(0, letters.lastIndex)
                    if (i == touching) return
                    touching = i
                    bubble = i
                    Kit.core.system.vibrate(HapticType.SELECTION)
                    select(letters[i])
                }
                if (letters.isEmpty()) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    pick(down.position.y)
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            pick(change.position.y)
                            change.consume()
                        }
                    } finally { touching = null }
                }
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            letters.forEachIndexed { i, l ->
                val active = if (touching != null) touching == i else l == current
                Box(Modifier.size(LetterHeight).background(if (active) AppColors.brand else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                    Text(l, maxLines = 1, style = TextStyle(fontSize = AppFonts.tiny, color = if (active) AppColors.textOnBrand else AppColors.textSecondary, fontWeight = FontWeight.Medium))
                }
            }
        }
    }
}
