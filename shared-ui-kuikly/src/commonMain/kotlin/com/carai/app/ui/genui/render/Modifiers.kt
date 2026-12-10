package com.carai.app.ui.genui.render

import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.ui.Modifier

fun Modifier.clickableNoIndication(onClick: () -> Unit): Modifier = this.clickable(onClick = onClick)
