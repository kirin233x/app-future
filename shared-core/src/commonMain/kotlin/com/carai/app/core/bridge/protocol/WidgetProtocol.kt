// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRWidgetModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.nativeArgs

internal object WidgetProtocol {
    const val MODULE = "KRWidgetModule"
    const val VERSION = 1

    fun update(native: NativeChannel, id: String, title: String, value: String, unit: String, progress: Int, progressText: String, status: String, footer: String, hint: String, link: String) =
        native.post(MODULE, "update", nativeArgs("id" to id, "title" to title, "value" to value, "unit" to unit, "progress" to progress, "progressText" to progressText, "status" to status, "footer" to footer, "hint" to hint, "link" to link))
}
