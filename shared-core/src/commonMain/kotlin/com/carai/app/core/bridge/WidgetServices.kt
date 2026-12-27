package com.carai.app.core.bridge

import com.carai.app.core.bridge.protocol.WidgetProtocol
import com.carai.app.core.widget.HomeWidgetContent
import com.carai.app.core.widget.HomeWidgetService

/** 桌面小组件（KRWidgetModule，只发不收）。协议见 docs/modules/bridge.md */
class NativeHomeWidgetService(private val channel: NativeChannel) : HomeWidgetService {
    override fun update(id: String, content: HomeWidgetContent) = with(content) {
        WidgetProtocol.update(channel, id, title, value, unit, progress, progressText, status, footer, hint, link)
    }
}
