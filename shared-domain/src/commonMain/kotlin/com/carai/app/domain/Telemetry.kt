package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.crash.CrashUploader
import com.carai.app.core.env.EnvironmentManager
import com.carai.app.domain.agreement.AgreementManager
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.session.SessionManager

/**
 * 埋点和崩溃上报：跟随登录账号和环境，受隐私协议控制。同意前不采集埋点，崩溃只留在本机；撤回后立即停止。
 * 需要用户授权才能初始化的统计类 SDK 放 [enable]。设备标识（请求头 `X-Device-Id`）由 `AppGraph.commonHeaders` 控制。
 */
internal class Telemetry(
    private val core: CoreGraph,
    private val session: SessionManager,
    private val agreements: AgreementManager,
    private val env: EnvironmentManager,
    private val crashUploader: () -> CrashUploader,
) {
    /** 公共参数和账号监听只登记一次；撤回后再次同意不重复登记 */
    private var prepared = false

    /** App 启动后调用一次 */
    fun start() {
        core.crash.setContext("env", env.current.value.id)
        core.crash.setUser(session.current?.user?.id)
        session.addListener { core.crash.setUser(it?.user?.id) }
        env.addListener { _, new ->
            core.crash.setContext("env", new.id)
            core.tracker.putCommonParams(mapOf("env" to new.id))
        }
        if (agreements.isAccepted(Agreements.PRIVACY)) enable()
        agreements.addListener { a, ok -> if (a == Agreements.PRIVACY) { if (ok) enable() else disable() } }
    }

    private fun enable() {
        core.tracker.enabled = true
        if (core.crash.uploader == null) core.crash.uploader = crashUploader()
        core.crash.uploadEnabled = true
        // 授权前登录的用户 id 没有传给崩溃 SDK，这里补上
        core.crash.setUser(session.current?.user?.id)
        if (prepared) return
        prepared = true
        val d = core.device
        core.tracker.putCommonParams(
            mapOf("platform" to d.platformName, "os" to d.osVersion, "app_version" to d.appVersion, "build" to d.versionCode, "channel" to d.channel, "device_id" to d.deviceId, "env" to env.current.value.id),
        )
        core.tracker.setUserId(session.current?.user?.id)
        session.addListener { core.tracker.setUserId(it?.user?.id) }
    }

    private fun disable() {
        core.tracker.enabled = false
        core.crash.uploadEnabled = false
    }
}
