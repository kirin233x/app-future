package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontFamily
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 单个组件的演示页，内容取自 [Catalog]，参数 id */
@Page(Pages.COMPONENT_DEMO)
internal class ComponentDemoPage : AppPage() {
    @Composable
    override fun Content() {
        val demo = Catalog.of(params.optString("id"))
        val overlay = LocalOverlay.current
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(demo?.title ?: "组件", topInset)
            if (demo == null) { EmptyView("没有这个组件的演示"); return@Column }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(AppDimens.pagePadding, AppDimens.space3, AppDimens.pagePadding, AppDimens.space6 + bottomInset.dp)) {
                item(key = "summary") {
                    Text(demo.summary, Modifier.padding(bottom = AppDimens.space4), style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
                }
                item(key = "demo") { Column { demo.content(DemoScope(graph, topInset, bottomInset)) } }
                if (demo.code.isNotEmpty()) item(key = "code") {
                    DemoSection("代码") {
                        Row {
                            Text(demo.code, Modifier.weight(1f), style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textBody, fontFamily = FontFamily.Monospace))
                            AppIcon(AppIcons.COPY, Modifier.a11y(i18n("common_copy")).throttleClick { graph.core.system.copyToClipboard(demo.code); overlay.toast("已复制") }, tint = AppColors.textSecondary)
                        }
                    }
                }
            }
        }
    }
}
