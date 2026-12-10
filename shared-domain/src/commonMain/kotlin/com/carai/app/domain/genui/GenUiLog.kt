package com.carai.app.domain.genui

import com.carai.app.core.log.Log

/** GenUI 模块的日志出口，统一走 shared-core 的 [Log]（各端由 PlatformServices.logSink 接到原生日志）。 */
object GenUiLog {
    private const val PREFIX = "GenUI."
    fun i(tag: String, msg: String) = Log.i(PREFIX + tag, msg)
    fun w(tag: String, msg: String) = Log.w(PREFIX + tag, msg)
    fun e(tag: String, msg: String) = Log.e(PREFIX + tag, msg)
}
