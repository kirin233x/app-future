package com.carai.app.ui.debug

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.domain.AppGraph
import com.carai.app.domain.genui.CardSample
import com.carai.app.domain.genui.CardSamples
import com.carai.app.domain.genui.dsl.DslParser
import com.carai.app.ui.contract.ModuleViews
import com.carai.app.ui.demo.Output
import com.carai.app.ui.genui.render.RenderEnv
import com.carai.app.ui.genui.render.RenderNode
import com.carai.app.uikit.components.AppTextArea
import com.carai.app.uikit.components.Chip
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.ExperimentalLayoutApi
import com.tencent.kuikly.compose.foundation.layout.FlowRow
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.unit.dp

/** 调试面板的卡片联调：看助手的卡片组件长什么样，改 DSL 和数据立刻看到效果和写错的地方。点按钮只提示，不执行 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CardSection(graph: AppGraph) {
    val overlay = LocalOverlay.current
    val samples = remember { CardSamples.all + graph.moduleCards.map { CardSample(it.def.name, it.example) } }
    var picked by remember { mutableStateOf(CardSamples.all.first()) }
    var dsl by remember { mutableStateOf(picked.dsl) }
    var json by remember { mutableStateOf(CardSamples.DATA) }
    val parser = remember { DslParser(graph.cardComponents, graph.assistant.toToolRegistry()) }
    val card = remember(dsl) { parser.parse(dsl) }
    val data = remember(json) { CardSamples.data(json) }
    val env = remember { RenderEnv(onAction = { action, label -> overlay.toast("「$label」会调用 ${action.tool} ${action.args}") }, cards = ModuleViews.cards) }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        samples.forEach { s -> Chip(s.title, selected = s == picked) { picked = s; dsl = s.dsl } }
    }
    val root = card.root
    if (root != null && data != null) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg).padding(AppDimens.space4)) { RenderNode(root, data, env, "debug-card") }
    }
    val problems = card.issues.map { it.toString() } + listOfNotNull("数据不是合法的 JSON 对象".takeIf { data == null })
    if (problems.isNotEmpty()) Output(problems.joinToString("\n"))
    AppTextArea(dsl, { dsl = it }, "卡片 DSL", maxLength = MAX_LENGTH, showCount = false)
    AppTextArea(json, { json = it }, "数据，卡片里用 sample.xxx 引用", maxLength = MAX_LENGTH, showCount = false)
}

private const val MAX_LENGTH = 5000
