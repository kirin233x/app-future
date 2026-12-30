package com.carai.app.uikit.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import com.carai.app.uikit.components.LocalTabActive
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.IntOffset

/**
 * 几块内容轮流显示、切回来要保持原样时用：[active] 为 false 时移出可视区但保留状态，读屏也读不到，
 * 循环动画和轮询按 [LocalTabActive] 停掉，内存紧张时放掉图片。主页的各个 Tab、爱车页的车况都用它
 */
@Composable
fun KeepAlive(active: State<Boolean>, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().hiddenFromReader(!active.value).offset { IntOffset(if (active.value) 0 else 20000, 0) }) {
        CompositionLocalProvider(LocalTabActive provides active) { ReleaseWhenHidden(active, content) }
    }
}
