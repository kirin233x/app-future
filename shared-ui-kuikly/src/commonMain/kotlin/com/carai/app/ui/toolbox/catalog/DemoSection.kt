package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ColumnScope
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.dp

/** 演示页的一个小节：小标题在卡片外，内容在白底卡片里。[plain] = true 时不加卡片（内容自己带背景 / 通栏） */
@Composable
internal fun DemoSection(title: String, plain: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = AppDimens.space5), verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
        Text(title, Modifier.padding(horizontal = 4.dp), style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
        val body = if (plain) Modifier.fillMaxWidth()
        else Modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg).padding(AppDimens.space4)
        Column(body, verticalArrangement = Arrangement.spacedBy(AppDimens.space3), content = content)
    }
}
