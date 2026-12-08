package com.carai.genui

/**
 * genui-core 的日志出口。默认打印到 stdout，宿主（Kuikly 页面）可替换为 KLog。
 */
object GenUiLog {
    var sink: (level: String, tag: String, msg: String) -> Unit = { level, tag, msg ->
        println("[$level][$tag] $msg")
    }

    fun i(tag: String, msg: String) = sink("I", tag, msg)
    fun w(tag: String, msg: String) = sink("W", tag, msg)
    fun e(tag: String, msg: String) = sink("E", tag, msg)
}
