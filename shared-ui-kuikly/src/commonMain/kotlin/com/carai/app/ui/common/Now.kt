package com.carai.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.domain.AppGraph
import kotlinx.coroutines.delay

/** 每分钟更新一次的当前时间：页面一直开着时，车况会从「实时」变成「过期」，临时静音会到期 */
@Composable
internal fun rememberNow(graph: AppGraph): Long {
    var now by remember { mutableStateOf(graph.clock.nowMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(MINUTE_MS)
            now = graph.clock.nowMillis()
        }
    }
    return now
}

private const val MINUTE_MS = 60_000L
