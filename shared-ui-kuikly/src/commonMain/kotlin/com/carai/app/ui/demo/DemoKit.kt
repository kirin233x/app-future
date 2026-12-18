package com.carai.app.ui.demo

import androidx.compose.runtime.Composable
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.LazyListScope
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.dp

/** 演示页通用骨架：顶栏 + 可滚动卡片列表 */
@Composable
internal fun DemoScaffold(title: String, topInset: Float, bottomInset: Float, showBack: Boolean = true, content: LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        AppTopBar(title, topInset, showBack)
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(top = 12.dp, bottom = (bottomInset + 24).dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

internal fun LazyListScope.section(title: String, content: @Composable () -> Unit) {
    item(key = title) {
        Column(Modifier.padding(horizontal = 16.dp)) { AppCard(title) { content() } }
    }
}

/** 结果输出区 */
@Composable
internal fun Output(text: String) {
    if (text.isEmpty()) return
    Text(
        text,
        modifier = Modifier.fillMaxWidth().background(AppColors.subtleBg).padding(10.dp),
        style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textBody),
    )
}
