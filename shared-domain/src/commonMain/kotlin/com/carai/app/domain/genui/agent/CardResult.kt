package com.carai.app.domain.genui.agent

import com.carai.app.domain.genui.binding.DataContext
import com.carai.app.domain.genui.dsl.ParseIssue
import com.carai.app.domain.genui.dsl.UiNode

/** 一次问答的产物：渲染树 + 渲染用的真实数据 + 解析日志 */
data class CardResult(
    val root: UiNode?,
    val data: DataContext,
    val issues: List<ParseIssue> = emptyList(),
    val rawDsl: String = "",
    /** 工具调用轨迹，便于调试 */
    val trace: List<String> = emptyList(),
    val error: String? = null,
)
