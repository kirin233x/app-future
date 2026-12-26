package com.carai.app.ui.pages

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 降级页：页面名写错、旧版本收到新链接时打开，不白屏。调试包额外显示原因，方便开发定位 */
@Page(Pages.NOT_FOUND)
internal class NotFoundPage : AppPage() {
    @Composable
    override fun Content() {
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar("", topInset)
            Box(Modifier.weight(1f).fillMaxWidth().padding(start = 32.dp, end = 32.dp, bottom = 96.dp), contentAlignment = Alignment.Center) {
                val detail = listOf(params.optString("reason"), params.optString("page")).filter { it.isNotEmpty() }.joinToString(i18n("page_colon"))
                EmptyView(
                    i18n("page_page_unavailable") + if (graph.config.debug && detail.isNotEmpty()) i18n("page_debug_detail", detail) else "",
                ) {
                    AppButton(i18n("page_back_to_home"), Modifier.width(160.dp)) { Router.toMain() }
                }
            }
        }
    }
}
