package com.carai.app.ui.carsale

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HeaderHeight
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.LightStatusBar
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.core.annotations.Page

/**
 * 从链接、推送直接看某款车：`carai://car_model?id=X7`。画面和爱车页的「选车」一样，左上角是返回。
 * 参数 id 不分大小写；不传时接着上次看的，已下架的会提示并显示别的车
 */
@Page(Pages.CAR_MODEL)
internal class CarModelPage : AppPage() {
    @Composable
    override fun Content() {
        var dark by remember { mutableStateOf(false) }
        LightStatusBar(dark)
        Showroom(graph, topInset, bottomInset + 20f, initial = params.optString("id"), onDark = { dark = it }) { BackHeader(i18n("car_sale")) }
    }
}

/** 盖在画面上的返回栏，不带底色 */
@Composable
internal fun BackHeader(title: String) {
    Row(Modifier.fillMaxWidth().height(HeaderHeight).padding(horizontal = AppDimens.space1), verticalAlignment = Alignment.CenterVertically) {
        AppIconButton(AppIcons.BACK, i18n("ui_back"), tint = AppColors.textPrimary) { Router.back() }
        Text(title, color = AppColors.textPrimary, fontSize = AppFonts.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
