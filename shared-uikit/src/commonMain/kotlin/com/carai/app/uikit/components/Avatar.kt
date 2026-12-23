package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import com.carai.app.core.util.Formats
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.compositeOver
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

/** 头像常用尺寸：评论 [S]、列表 [M]、详情 [L]、个人主页 [XL] */
object AvatarSize {
    val S = 24.dp
    val M = 40.dp
    val L = 56.dp
    val XL = 72.dp
}

/** 在线状态，显示在头像右下角 */
enum class AvatarStatus { ONLINE, BUSY, OFFLINE }

/**
 * 头像：有图显示图片；没图显示名字首字（底色按名字固定，同一个人总是同一个颜色）；名字也没有显示人形图标。
 * @param rounded true = 圆角方形（门店、品牌、群组）；false = 圆形（人）
 * ```
 * Avatar(user.avatar, user.name, size = AvatarSize.L, status = AvatarStatus.ONLINE)
 * ```
 */
@Composable
fun Avatar(
    url: String?,
    name: String = "",
    size: Dp = AvatarSize.M,
    modifier: Modifier = Modifier,
    rounded: Boolean = false,
    icon: IconData = AppIcons.USER,
    status: AvatarStatus? = null,
    onClick: (() -> Unit)? = null,
) {
    val shape = if (rounded) RoundedCornerShape(size / 5) else CircleShape
    val tone = avatarTone(name)
    Box(modifier.size(size)) {
        Box(
            Modifier.fillMaxSize().clip(shape).background(tone.copy(alpha = if (AppColors.isDark) 0.24f else 0.12f).compositeOver(AppColors.cardBg))
                .let { if (onClick != null) it.throttleClick(onClick = onClick) else it },
            contentAlignment = Alignment.Center,
        ) {
            when {
                !url.isNullOrBlank() -> AppImage(url, Modifier.fillMaxSize(), placeholder = Color.Transparent)
                name.isNotBlank() -> Text(name.trim().take(1).uppercase(), color = tone, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Medium, maxLines = 1)
                else -> AppIcon(icon, size = size * 0.55f, tint = tone, filled = true)
            }
        }
        if (status != null) {
            val dot = (size.value * 0.26f).coerceIn(8f, 16f).dp
            val color = when (status) {
                AvatarStatus.ONLINE -> AppColors.success
                AvatarStatus.BUSY -> AppColors.danger
                AvatarStatus.OFFLINE -> AppColors.disabled
            }
            Box(Modifier.align(Alignment.BottomEnd).size(dot).clip(CircleShape).background(AppColors.cardBg).padding(dot / 7)) {
                Box(Modifier.fillMaxSize().clip(CircleShape).background(color))
            }
        }
    }
}

@Composable
private fun avatarTone(name: String): Color {
    val tones = listOf(AppColors.brand, AppColors.success, AppColors.warning)
    return if (name.isBlank()) AppColors.brand else tones[name.sumOf { it.code } % tones.size]
}

/** 头像组的一项 */
@Immutable
data class AvatarData(val url: String? = null, val name: String = "")

/**
 * 叠放的头像组（「等 128 人参加」）。超出 [max] 个时最后显示 +N。
 * @param total 实际总人数，默认等于列表长度（列表只下发前几个时传真实值）
 * @param ringColor 头像之间的描边色，和所在背景一致
 */
@Composable
fun AvatarGroup(avatars: List<AvatarData>, modifier: Modifier = Modifier, max: Int = 4, total: Int = avatars.size, size: Dp = 32.dp, ringColor: Color = AppColors.cardBg) {
    if (avatars.isEmpty()) return
    val shown = avatars.take(max)
    val rest = total - shown.size
    val ring = 2.dp
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(-(size * 0.3f)), verticalAlignment = Alignment.CenterVertically) {
        shown.forEach { a ->
            Box(Modifier.clip(CircleShape).background(ringColor).padding(ring)) { Avatar(a.url, a.name, size) }
        }
        if (rest > 0) Box(Modifier.clip(CircleShape).background(ringColor).padding(ring)) {
            Box(Modifier.size(size).clip(CircleShape).background(AppColors.subtleBg), contentAlignment = Alignment.Center) {
                Text(Formats.badge(rest)?.let { if (it.endsWith("+")) it else "+$it" }.orEmpty(), color = AppColors.textSecondary, fontSize = (size.value * 0.34f).sp, maxLines = 1)
            }
        }
    }
}
