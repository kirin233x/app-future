package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

/** 设计基础：图标、颜色、字号 */
internal val foundationDemos = DemoGroup("设计基础", listOf(
    ComponentDemo("icons", "图标", "Icon", AppIcons.SPARKLE, "统一 24 网格的矢量图标：圆角粗线 + 实心选中态（自绘的车控图标只有线性）",
        code = "AppIcon(AppIcons.LOCK, size = AppDimens.iconL, tint = AppColors.brand, filled = selected)") {
        AppIcons.groups.forEach { (group, icons) -> DemoSection(group) { IconGrid(icons) } }
    },
    ComponentDemo("colors", "颜色", "Color", AppIcons.PALETTE, "语义色，深浅色自动切换", code = "Modifier.background(AppColors.cardBg)") {
        DemoSection("语义色") {
            listOf(
                "brand" to AppColors.brand, "brandSoft" to AppColors.brandSoft, "success" to AppColors.success, "warning" to AppColors.warning,
                "danger" to AppColors.danger, "textPrimary" to AppColors.textPrimary, "textBody" to AppColors.textBody, "textSecondary" to AppColors.textSecondary,
                "pageBg" to AppColors.pageBg, "subtleBg" to AppColors.subtleBg, "divider" to AppColors.divider, "disabled" to AppColors.disabled,
            ).forEach { (name, color) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                    Box(Modifier.size(56.dp, 32.dp).clip(RoundedCornerShape(AppDimens.radiusSmall)).background(color))
                    Text("AppColors.$name", style = TextStyle(fontSize = AppFonts.body, color = AppColors.textBody))
                }
            }
        }
    },
    ComponentDemo("typography", "字号", "Typography", AppIcons.TEXT, "五档字号", code = "TextStyle(fontSize = AppFonts.body)") {
        DemoSection("字号") {
            listOf("title" to AppFonts.title, "subtitle" to AppFonts.subtitle, "body" to AppFonts.body, "caption" to AppFonts.caption, "tiny" to AppFonts.tiny).forEach { (n, s) ->
                Text("$n ${s.value.toInt()}sp 智能座舱", style = TextStyle(fontSize = s, color = AppColors.textPrimary, fontWeight = if (n.endsWith("title")) FontWeight.Bold else FontWeight.Normal))
            }
        }
        DemoSection("对齐") {
            listOf("左对齐" to TextAlign.Start, "居中，文字应该在底色正中" to TextAlign.Center, "右对齐" to TextAlign.End).forEach { (s, align) ->
                Text(s, Modifier.background(AppColors.brandSoft), style = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary, textAlign = align))
            }
        }
    },
))

@Composable
private fun IconGrid(icons: List<IconData>) {
    icons.chunked(5).forEach { row ->
        Row(Modifier.fillMaxWidth()) {
            for (i in 0 until 5) Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                row.getOrNull(i)?.let { icon ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            AppIcon(icon, size = AppDimens.iconL)
                            if (!icon.stroke) AppIcon(icon, size = AppDimens.iconL, tint = AppColors.brand, filled = true)
                        }
                        Text(icon.name, Modifier.padding(top = 4.dp).height(24.dp), style = TextStyle(fontSize = 9.sp, color = AppColors.textSecondary))
                    }
                }
            }
        }
    }
}
