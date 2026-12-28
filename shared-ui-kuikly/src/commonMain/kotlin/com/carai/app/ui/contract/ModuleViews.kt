package com.carai.app.ui.contract

import androidx.compose.runtime.Composable
import com.carai.app.domain.AppGraph
import com.carai.app.ui.genui.render.CardRenderer

/**
 * 模块提供给别的模块嵌入的界面。用的一方只认识这里的声明，实现由 `runtime/ModuleAssembly.kt` 在启动时装上。
 * 只是跳过去看的用路由；只要数据的用 `domain/contract`；整块界面要嵌在自己页面里时才加到这里。
 */
internal object ModuleViews {
    /** 精选：我收藏的商品，自带加载、分页和空状态 */
    var favoriteProducts: @Composable (graph: AppGraph, bottomInset: Float) -> Unit = { _, _ -> }

    /** 各模块给助手的卡片组件，按组件名。定义在各模块 `XxxGraph.cards` */
    var cards: Map<String, CardRenderer> = emptyMap()
}
