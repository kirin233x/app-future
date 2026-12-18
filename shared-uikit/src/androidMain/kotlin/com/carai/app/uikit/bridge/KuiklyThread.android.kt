package com.carai.app.uikit.bridge

private val kuiklyThreadFlag = ThreadLocal<Boolean>()

internal actual fun markKuiklyThread() = kuiklyThreadFlag.set(true)

internal actual fun isKuiklyThread(): Boolean = kuiklyThreadFlag.get() == true
