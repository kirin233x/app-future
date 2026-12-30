package com.carai.app.uikit.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.carai.app.uikit.components.LocalTabActive
import kotlinx.coroutines.delay

/**
 * 一块地方轮流显示几个页面，切换要快：看过的留着，切回去马上显示、滚动位置还在，不重新加载。
 * 最多同时留 [max] 个，再多的放掉最久没看的；没看过的不提前创建；[pages] 里没有了的（解绑、订单完成）马上放掉。
 * ```
 * KeepAlivePages(current, pages, { it.key }) { it.Content() }
 * ```
 * 页面里用 [KeepFresh] 静默更新，切走后自动停
 */
@Composable
fun <T> KeepAlivePages(current: T, pages: List<T>, keyOf: (T) -> Any, max: Int = 3, content: @Composable (T) -> Unit) {
    val recent = remember { RecentKeys() }
    val parent = LocalTabActive.current
    val now by rememberUpdatedState(keyOf(current))
    val kept = recent.visit(keyOf(current), pages.map(keyOf), max)
    // 按 pages 的顺序摆，切换时不移动已有的页面
    pages.filter { keyOf(it) in kept }.forEach { page ->
        val id = keyOf(page)
        key(id) {
            val active = remember(parent) { derivedStateOf { parent.value && now == id } }
            KeepAlive(active) { content(page) }
        }
    }
}

/** 最近看过哪几个 */
internal class RecentKeys {
    private var keys = emptyList<Any>()

    /** 看了 [current]，返回现在该留着的；[all] 里没有的不留 */
    fun visit(current: Any, all: List<Any>, max: Int): Set<Any> {
        keys = (listOf(current) + keys.filter { it != current && it in all }).take(max.coerceAtLeast(1))
        return keys.toSet()
    }
}

/**
 * 看得见时让数据保持新的：显示出来时检查一次，之后每隔 [everyMillis] 检查一次；切走、进后台、被别的页面盖住时停掉，回来再继续。
 * 不显示加载中，失败也不打扰用户。[refresh] 要自己判断是不是够新，一般是 `kept.freshen(每隔多久)`
 */
@Composable
fun KeepFresh(everyMillis: Long, vararg keys: Any?, refresh: suspend () -> Unit) {
    val latest by rememberUpdatedState(refresh)
    val showing = rememberPageVisible() && LocalTabActive.current.value
    LaunchedEffect(showing, everyMillis, *keys) {
        while (showing) {
            latest()
            delay(everyMillis)
        }
    }
}
