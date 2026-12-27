package com.carai.app.uikit.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import com.carai.app.core.lifecycle.MemoryLevel
import com.carai.app.uikit.page.Kit

/** 这一块看不见、内存又很紧张：图片要让出内存，只保留占位和大小。`AppImage` 已经处理 */
internal val LocalImagesReleased = staticCompositionLocalOf<State<Boolean>> { mutableStateOf(false) }

/**
 * 看不见的内容在内存告急时放掉图片，滚动位置、输入内容等状态都保留。
 * 放掉之后一直等到 [visible] 才重新加载：压力缓解时不会让所有看不见的图片一起重新请求。
 */
@Composable
internal fun ReleaseWhenHidden(visible: State<Boolean>, content: @Composable () -> Unit) {
    val level = Kit.core.memory.level.collectAsState()
    val outer = LocalImagesReleased.current
    val released = remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        snapshotFlow { visible.value to (level.value == MemoryLevel.CRITICAL) }.collect { (shown, critical) ->
            if (shown) released.value = false else if (critical) released.value = true
        }
    }
    val state = remember(outer) { derivedStateOf { outer.value || released.value } }
    CompositionLocalProvider(LocalImagesReleased provides state, content = content)
}
