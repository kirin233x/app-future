package com.carai.app.android.host

import com.carai.app.ui.runtime.AppRuntime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HostConfigTest {
    /** 调试包能跳过证书校验、切换环境：宿主漏传、写错时必须按正式包处理 */
    @Test
    fun missingDebugFlagMeansRelease() {
        fun debug(value: String?) = AppRuntime.appConfigFrom { key -> value.takeIf { key == "debug" } }.debug
        listOf(null, "", "false", "0", "yes").forEach { assertFalse("$it", debug(it)) }
        assertTrue(debug("true") && debug("1"))
    }
}
