package com.carai.app.ui.genui.render

import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.semantics.Role

fun Modifier.clickableNoIndication(onClick: () -> Unit): Modifier = this.clickable(role = Role.Button, onClick = onClick)
