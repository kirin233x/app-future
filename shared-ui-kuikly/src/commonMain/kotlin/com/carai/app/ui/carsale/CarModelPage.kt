package com.carai.app.ui.carsale

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.util.LightStatusBar
import com.tencent.kuikly.core.annotations.Page

/**
 * 选车页。从爱车页的「选车」、链接、推送打开：`carai://car_model?id=X7`。
 * 参数 id 不分大小写；不传时用 category 的第一款，再没有就接着上次看的；已下架的会提示并显示别的车
 */
@Page(Pages.CAR_MODEL)
internal class CarModelPage : AppPage() {
    @Composable
    override fun Content() {
        var dark by remember { mutableStateOf(true) }
        LightStatusBar(dark)
        Showroom(graph, topInset, bottomInset, params.optString("id"), params.optString("category"), onDark = { dark = it }) { model ->
            BackHeader { ShowroomActions(graph, model) }
        }
    }
}
