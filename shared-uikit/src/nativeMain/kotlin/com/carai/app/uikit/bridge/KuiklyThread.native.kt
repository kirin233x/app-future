package com.carai.app.uikit.bridge

import kotlin.native.concurrent.ThreadLocal

@ThreadLocal
private object KuiklyThreadFlag {
    var marked = false
}

internal actual fun markKuiklyThread() {
    KuiklyThreadFlag.marked = true
}

internal actual fun isKuiklyThread(): Boolean = KuiklyThreadFlag.marked
