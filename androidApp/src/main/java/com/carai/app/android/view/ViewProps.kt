package com.carai.app.android.view

import android.view.View
import com.tencent.kuikly.core.render.android.export.IKuiklyRenderViewExport
import com.tencent.kuikly.core.render.android.export.IKuiklyRenderViewPropExternalHandler

/** 共享层用 setProp 设置、Kuikly 不认识的属性 */
internal object ViewProps : IKuiklyRenderViewPropExternalHandler {
    /** 读屏跳过这个视图和里面的所有内容（共享层 Accessibility.kt 的 hiddenFromReader）："1" 跳过，"0" 恢复 */
    private const val A11Y_HIDDEN = "a11yHidden"

    override fun setViewExternalProp(renderViewExport: IKuiklyRenderViewExport, propKey: String, propValue: Any): Boolean {
        if (propKey != A11Y_HIDDEN) return false
        renderViewExport.view().importantForAccessibility =
            if (propValue == "1") View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        return true
    }

    /** 视图会被复用给别的内容，要还原 */
    override fun resetViewExternalProp(renderViewExport: IKuiklyRenderViewExport, propKey: String): Boolean {
        if (propKey != A11Y_HIDDEN) return false
        renderViewExport.view().importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        return true
    }
}
