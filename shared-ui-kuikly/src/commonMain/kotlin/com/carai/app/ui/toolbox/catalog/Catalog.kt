package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import com.carai.app.domain.AppGraph
import com.carai.app.uikit.icons.IconData

/** 演示内容里可用的环境 */
internal class DemoScope(val graph: AppGraph, val topInset: Float, val bottomInset: Float)

/**
 * 一个组件的演示页（工具箱里的一格）。
 * @param id 全局唯一，页面地址 `carai://component_demo?id=<id>`
 * @param code 最常用的一段调用示例，展示在演示下方、可复制
 * @param content 若干个 [DemoSection]，按「基础用法 → 状态 → 变体」排列
 */
internal class ComponentDemo(
    val id: String,
    val title: String,
    val nameEn: String,
    val icon: IconData,
    val summary: String,
    val code: String = "",
    val content: @Composable DemoScope.() -> Unit,
)

internal class DemoGroup(val title: String, val demos: List<ComponentDemo>)

/** 组件目录：uikit 每个对外组件都要在这里有演示。新增组件 → 在对应的 XxxDemos.kt 加一项，页面和路由不用改 */
internal object Catalog {
    val groups: List<DemoGroup> by lazy {
        listOf(foundationDemos, navigationDemos, inputDemos, displayDemos, feedbackDemos, containerDemos, mediaDemos, motionDemos)
    }

    fun of(id: String): ComponentDemo? = groups.firstNotNullOfOrNull { g -> g.demos.firstOrNull { it.id == id } }

    fun search(keyword: String): List<DemoGroup> {
        val k = keyword.trim()
        if (k.isEmpty()) return groups
        return groups.map { g -> DemoGroup(g.title, g.demos.filter { d -> listOf(d.title, d.nameEn, d.id, d.summary).any { it.contains(k, ignoreCase = true) } }) }
            .filter { it.demos.isNotEmpty() }
    }
}
