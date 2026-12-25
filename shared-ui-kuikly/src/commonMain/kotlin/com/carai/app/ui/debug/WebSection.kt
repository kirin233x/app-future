package com.carai.app.ui.debug

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.time.DateTimes
import com.carai.app.core.web.WebOpenDecision
import com.carai.app.domain.AppGraph
import com.carai.app.ui.demo.Output
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.InfoRow
import com.carai.app.uikit.components.AppTextField
import com.carai.app.uikit.components.Chip
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.ExperimentalLayoutApi
import com.tencent.kuikly.compose.foundation.layout.FlowRow
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp

/** 调试面板的网页联调：看一个网址从某个入口打开时用哪条规则、能调哪些方法，以及最近的调用结果 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WebSection(graph: AppGraph) {
    val web = graph.web
    var url by remember { mutableStateOf("https://h5.example.com/") }
    var sceneId by remember { mutableStateOf("") }
    var out by remember { mutableStateOf("") }
    val calls by web.calls.records.collectAsState()
    AppTextField(url, { url = it }, "https://", maxLength = 500)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (listOf("") + web.allScenes.map { it.id }).forEach { id -> Chip(id.ifEmpty { "不指定入口" }, selected = id == sceneId) { sceneId = id } }
    }
    val scene = web.sceneOf(sceneId)
    when (val d = web.prepare(url, scene)) {
        is WebOpenDecision.Block -> InfoRow("结果", d.message, AppColors.danger)
        is WebOpenDecision.Rewrite -> {
            val site = web.policy.siteOf(d.url)
            val scopes = web.scopesOf(site, scene)
            InfoRow("最终地址", d.url)
            InfoRow("命中规则", site.name)
            InfoRow("权限", scopes.joinToString(" "))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("可用方法", Modifier.weight(1f), variant = ButtonVariant.Secondary) {
                    out = web.allMethods.filter { it.scope in scopes }.joinToString("\n") { "${it.name}  ${it.description}" } +
                        "\n\n事件：" + web.allTopics.filter { it.scope in scopes }.joinToString("、") { it.name }
                }
                AppButton("打开", Modifier.weight(1f)) { Router.openWeb(url, scene = sceneId) }
            }
        }
        WebOpenDecision.Proceed -> Unit
    }
    InfoRow("最近调用", "${calls.size} 条（不含参数）")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppButton("查看", Modifier.weight(1f), variant = ButtonVariant.Secondary) {
            out = calls.joinToString("\n") { c -> "${DateTimes.formatMillis(c.timeMillis, "HH:mm:ss")} ${c.method} → ${c.code}${c.detail.let { if (it.isEmpty()) "" else "（$it）" }}  ${c.origin} ${c.scene}" }
                .ifEmpty { "（暂无，打开一个网页再回来）" }
        }
        AppButton("清空", Modifier.weight(1f), variant = ButtonVariant.Secondary) { web.calls.clear(); out = "" }
    }
    if (out.isNotEmpty()) Output(out)
}
