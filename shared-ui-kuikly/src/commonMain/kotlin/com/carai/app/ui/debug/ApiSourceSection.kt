package com.carai.app.ui.debug

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.domain.AppGraph
import com.carai.app.uikit.components.AppSwitch
import com.carai.app.uikit.components.InfoRow
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.rememberSafeScope
import kotlinx.coroutines.launch

/** 每个业务走真接口还是 Mock：打开 = 真接口 */
@Composable
internal fun ApiSourceSection(graph: AppGraph) {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    val sources = graph.apiSources
    var selected by remember { mutableStateOf(sources.selected()) }
    fun select(id: String, real: Boolean) {
        sources.select(id, real)
        selected = sources.selected()
    }

    var expanded by remember { mutableStateOf(false) }
    ListItem(
        "真接口 ${selected.size} 个，Mock ${sources.businesses.size - selected.size} 个", if (expanded) "收起" else "展开",
        subtitle = (if (selected != sources.active) "有改动，杀掉 App 再打开生效。" else "") + selected.joinToString().ifEmpty { "全部是 Mock" },
        onClick = { expanded = !expanded },
    )
    if (sources.unknown.isNotEmpty()) InfoRow("配置写错了", sources.unknown.joinToString(), AppColors.danger)
    if (expanded) sources.businesses.forEach { b ->
        ListItem(b, subtitle = if ((b in selected) != (b in sources.active)) "重启后生效" else null, showArrow = false, trailing = {
            AppSwitch(b in selected, { real ->
                if (!real) select(b, false) else scope.launch {
                    if (overlay.confirm("「${b}」换成真接口？", "重启后请求会发到「${graph.env.current.value.name}」的服务器，提交和控车都是真的")) select(b, true)
                }
            })
        })
    }
}
