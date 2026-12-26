package com.carai.app.core.bridge

import com.carai.app.core.bridge.NativeModuleNames as M
import com.carai.app.core.widget.HomeWidgetContent
import com.carai.app.core.widget.HomeWidgetService

/** 桌面小组件（KRWidgetModule，只发不收）。协议见 docs/modules/bridge.md */
class NativeHomeWidgetService(private val channel: NativeChannel) : HomeWidgetService {
    override fun update(id: String, content: HomeWidgetContent) = with(content) {
        channel.post(
            M.WIDGET, "update",
            nativeArgs(
                "id" to id, "title" to title, "value" to value, "unit" to unit, "progress" to progress, "progressText" to progressText,
                "status" to status, "footer" to footer, "hint" to hint, "link" to link,
            ),
        )
    }
}
