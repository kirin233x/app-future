package com.carai.app.ui.debug

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.domain.AppGraph
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.assistant.understand.LocalExplanation
import com.carai.app.domain.assistant.understand.LocalPlan
import com.carai.app.domain.assistant.understand.LocalSource
import com.carai.app.domain.assistant.understand.SpokenDelay
import com.carai.app.ui.demo.Output
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppTextField
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier

/** 调试面板的助手联调：看一句话在手机上被听成什么、由哪一步认出来。只分析，不执行，也不联网 */
@Composable
internal fun AssistantSection(graph: AppGraph) {
    var text by remember { mutableStateOf("空调再低两度") }
    var out by remember { mutableStateOf("") }
    AppTextField(text, { text = it }, "输入一句话", maxLength = 100)
    AppButton("分析（不执行）", Modifier.fillMaxWidth(), enabled = text.isNotBlank()) {
        out = report(graph, text.trim(), graph.assistantUnderstanding.explain(text.trim()))
    }
    if (out.isNotEmpty()) Output(out)
}

private fun report(graph: AppGraph, text: String, e: LocalExplanation): String {
    val lines = mutableListOf("由谁认出：${sourceName(e.source)}")
    e.guess?.let { lines += "模型猜测：${it.intent ?: "不是任何功能"}  把握 ${percent(it.confidence)}  ${it.slots.ifEmpty { "" }}" }
    val calls = when (val p = e.plan) {
        is LocalPlan.Run -> p.calls.also { lines += if (p.readOnly) "结论：在问原因或结果，只查询" else "结论：把握足够，直接处理" }
        LocalPlan.Inquire -> emptyList<FunctionCall>().also { lines += "结论：在问原因或结果，本地没有对应的查询；交给云端（只读）" }
        is LocalPlan.Unsure -> listOf(p.call).also { lines += "结论：不确定，交给云端或反问" + p.problem?.let { "（$it）" }.orEmpty() }
        is LocalPlan.Declined -> emptyList<FunctionCall>().also { lines += "结论：用户说了不要做 ${p.function}" }
        LocalPlan.NotFound -> emptyList<FunctionCall>().also { lines += "结论：没听懂，交给云端" }
    }
    calls.forEach { c ->
        val f = graph.assistant[c.name] ?: return@forEach
        lines += "\n${f.name}  ${f.title}"
        lines += "参数：${c.args.ifEmpty { "无" }}"
        f.params.filter { it.required && it.name !in c.args }.forEach { lines += "缺少参数，会反问：${it.ask ?: it.description}" }
        lines += "风险：${f.risk}"
        if (f.requires.isNotEmpty()) lines += "前置条件：${f.requires.joinToString { it::class.simpleName.orEmpty() }}"
        if (f.immediate && SpokenDelay.mentioned(text)) lines += "说的是以后，不能定时，会先问要不要现在做"
    }
    return lines.joinToString("\n")
}

private fun sourceName(s: LocalSource) = when (s) {
    LocalSource.INQUIRY -> "问原因或结果"
    LocalSource.EXAMPLE -> "原话（examples / openers）"
    LocalSource.DECLINED -> "否定说法"
    LocalSource.SPLIT -> "拆成多步"
    LocalSource.PATTERN -> "固定句式（patterns / sayings）"
    LocalSource.MODEL -> "本地小模型"
}

private fun percent(v: Float) = "${(v * 100).toInt()}%"
