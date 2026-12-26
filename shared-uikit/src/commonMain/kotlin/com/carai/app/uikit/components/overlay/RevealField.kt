package com.carai.app.uikit.components.overlay

import com.tencent.kuikly.compose.gestures.KuiklyScrollInfo
import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.views.ScrollerView

/** 输入框与键盘之间至少留的距离：输入框自己的内边距 + 一行错误提示 */
private const val MARGIN = 32f

/**
 * 把输入框滚到最近的纵向滚动容器的可见范围内。Kuikly Compose 没有实现官方的 bringIntoView，所以直接按原生视图的位置计算。
 * @param shrink 滚动容器接下来还会变矮多少
 * @return 是否滚动了
 */
internal fun DeclarativeBaseView<*, *>.revealInScroller(shrink: Float): Boolean {
    val size = renderView?.currentFrame?.height ?: return false
    var top = 0f
    var view: DeclarativeBaseView<*, *>? = this
    while (view != null) {
        top += view.renderView?.currentFrame?.y ?: 0f
        val scroller = view.domParent?.let { (it as? ScrollerView<*, *>) ?: (it.domParent as? ScrollerView<*, *>)?.takeIf { s -> s.contentView === it } }
        if (scroller != null && scroller.isVertical) {
            val viewport = (scroller.renderView?.currentFrame?.height ?: 0f) - shrink
            val offset = scroller.curOffsetY
            val delta = revealDelta(top - offset, size, viewport)
            if (delta != 0f) scroller.setContentOffset(0f, (offset + delta).coerceAtLeast(0f), animated = true)
            return delta != 0f
        }
        view = view.domParent
    }
    return false
}

/** 整页要上移多少才能让输入框离开 [keyboard] 高的键盘；没被盖住则为 0。[pan] 为已经上移的距离 */
internal fun DeclarativeBaseView<*, *>.coveredBy(keyboard: Float, pan: Float): Float {
    val size = renderView?.currentFrame?.height ?: return 0f
    var top = 0f
    var view: DeclarativeBaseView<*, *>? = this
    while (view != null) {
        top += view.renderView?.currentFrame?.y ?: 0f
        view = view.domParent
        if (view is ScrollerView<*, *>) top -= view.curOffsetY
    }
    val hidden = top + pan + size - (getPager().pageData.pageViewHeight - keyboard)
    return if (hidden > 0f) hidden + MARGIN else 0f
}

/** 要滚动多少才能露出来：正数往下滚，0 不用动。放不下整个输入框时优先露出顶部 */
internal fun revealDelta(top: Float, size: Float, viewport: Float): Float = when {
    top < 0f || size + MARGIN > viewport -> top - MARGIN.coerceAtMost(top.coerceAtLeast(0f))
    top + size + MARGIN > viewport -> top + size + MARGIN - viewport
    else -> 0f
}

private val ScrollerView<*, *>.isVertical: Boolean
    get() = (extProps[SCROLL_INFO] as? KuiklyScrollInfo)?.isVertical() ?: false

/** Kuikly 内部常量 KuiklyInfoKey 的值，升级 Kuikly 时核对 */
private const val SCROLL_INFO = "KuiklyInfoKey"
