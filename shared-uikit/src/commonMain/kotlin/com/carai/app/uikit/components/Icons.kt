package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

/**
 * 统一图标出口：页面只用 `AppIcons.X` 和 [AppIcon]，不直接写字符。
 * 现在是文字图标（零资源、随主题着色）；换成设计稿图片时，只需把 [AppIcon] 改成按名字加载
 * `ImageUri.commonAssets("icon_$name")`，页面不用动。
 */
object AppIcons {
    const val BACK = "‹"
    const val ARROW_RIGHT = "›"
    const val CLOSE = "✕"
    const val SEARCH = "⌕"
    const val MORE = "⋯"
    const val ADD = "+"
    const val MINUS = "−"
    const val CHECK = "✓"
    const val STAR = "★"
    const val STAR_EMPTY = "☆"
    const val HEART = "♥"
    const val HEART_EMPTY = "♡"
    const val COMMENT = "✎"
    const val SHARE = "⇪"
    const val BELL = "◔"
    const val SETTINGS = "⚙"
    const val LOCATION = "⌖"
    const val NAVIGATE = "➤"
    const val PHONE = "✆"
    const val CAMERA = "◉"
    const val IMAGE = "▣"

    // 车控
    const val LOCK = "⊠"
    const val UNLOCK = "⊡"
    const val WINDOW = "◫"
    const val TRUNK = "⊓"
    const val AC = "❄"
    const val HEAT = "☀"
    const val LIGHT = "✺"
    const val HORN = "♪"
    const val BATTERY = "▮"
    const val CHARGE = "⚡"
    const val KEY = "⚿"
    const val CAR = "⛟"
    const val TIRE = "◎"
    const val SEAT = "♨"
    const val WRENCH = "⚒"

    // Tab
    const val TAB_COMMUNITY = "◍"
    const val TAB_MALL = "◈"
    const val TAB_CAR = "⛟"
    const val TAB_SERVICE = "✚"
    const val TAB_ME = "☺"

    /** 服务端下发的图标 key → 图标；不认识的 key 返回 [MORE]，老版本 App 遇到新入口不会空白 */
    fun of(key: String): String = byKey[key] ?: MORE

    private val byKey by lazy {
        mapOf(
            "location" to LOCATION, "phone" to PHONE, "camera" to CAMERA, "image" to IMAGE, "star" to STAR, "heart" to HEART,
            "comment" to COMMENT, "lock" to LOCK, "ac" to AC, "heat" to HEAT, "battery" to BATTERY, "charge" to CHARGE,
            "key" to KEY, "car" to CAR, "tire" to TIRE, "seat" to SEAT, "wrench" to WRENCH, "settings" to SETTINGS, "bell" to BELL,
        )
    }
}

/** 图标：[size] 是图标框大小，字符按 80% 绘制并居中 */
@Composable
fun AppIcon(icon: String, modifier: Modifier = Modifier, size: Dp = 20.dp, tint: Color = AppColors.textPrimary) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Text(icon, style = TextStyle(fontSize = (size.value * 0.8f).sp, color = tint, textAlign = TextAlign.Center))
    }
}
