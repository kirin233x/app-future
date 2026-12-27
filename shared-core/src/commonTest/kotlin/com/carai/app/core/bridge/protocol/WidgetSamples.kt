// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRWidgetModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object WidgetSamples {
    const val UPDATE_PARAMS = """{"id": "vehicle", "title": "我的座驾", "value": "486", "unit": "km", "progress": 72, "progressText": "72%", "status": "已上锁", "footer": "更新于 10:32", "hint": "", "link": "carai://home"}"""

    fun channel() = FakeNativeChannel()
}
