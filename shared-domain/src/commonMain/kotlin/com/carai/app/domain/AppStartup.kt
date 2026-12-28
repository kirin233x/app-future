package com.carai.app.domain

import com.carai.app.core.platform.NativeSdks
import com.carai.app.core.startup.LaunchReason
import com.carai.app.core.startup.StartupStage
import com.carai.app.core.startup.StartupTask
import com.carai.app.domain.push.PushRegistrar
import com.carai.app.domain.realtime.RealtimeDispatcher
import kotlinx.coroutines.launch

/**
 * 公共的启动任务。业务模块的写在自己的 `XxxGraph.startupTasks`，和页面有关的写在 ui 层的 `AppRuntime`。
 * 什么任务放哪个阶段见 docs/modules/startup.md。
 */
internal fun AppGraph.commonStartupTasks(): List<StartupTask> = listOf(
    StartupTask("crash", StartupStage.PROCESS) { scope ->
        core.fileLog.start(scope)
        core.crash.importNative()
        core.crash.start(scope)
    },
    StartupTask("system_state", StartupStage.PROCESS) { scope ->
        core.memory.scope = scope
        core.observeSystem()
        // 没等到启动成功就切到后台：用户自己离开的，不算失败。每次离开都要看：可能是后台拉起之后才打开的，也可能刚退出安全模式
        core.lifecycle.onLeave { core.launchGuard.left() }
    },
    StartupTask("launch_count", StartupStage.AFTER_PAGE) { settings.recordLaunch() },
    StartupTask("offline_queue", StartupStage.AFTER_PAGE) { scope -> core.offline.start(scope) },
    StartupTask("uploads", StartupStage.AFTER_PAGE, after = setOf("community_drafts"), needsPrivacy = true) { scope -> uploads.start(scope) },
    StartupTask("remote_config", StartupStage.AFTER_PAGE, needsPrivacy = true, essential = true) { scope ->
        core.lifecycle.onReturn { scope.launch { remoteConfig.refresh(minIntervalMs = 30 * 60_000L) } }
        remoteConfig.refresh()
    },
    StartupTask("promotions", StartupStage.AFTER_PAGE, needsPrivacy = true) { promotions.refresh() },
    StartupTask("push", StartupStage.AFTER_PAGE, setOf(LaunchReason.NORMAL, LaunchReason.PUSH), needsPrivacy = true) { scope ->
        scope.launch { PushRegistrar(core.notifications, sessionManager, apiClient).run() }
    },
    StartupTask("realtime", StartupStage.AFTER_PAGE, needsPrivacy = true) { scope ->
        scope.launch {
            RealtimeDispatcher(
                socket, onMessage = { message.messages.receive(it) }, onUnreadChanged = { message.messages.refreshUnread(fresh = true) },
                onVehicleChanged = { vehicles.refreshStatus(fresh = true) },
            ).run()
        }
        socket.start(scope)
    },
    StartupTask("assistant_history", StartupStage.AFTER_PAGE) { scope -> scope.launch { assistantHistory().follow() } },
    StartupTask("web_engine", StartupStage.IDLE, needsPrivacy = true) { core.system.initSdk(NativeSdks.WEB_ENGINE) },
    StartupTask("splash_images", StartupStage.IDLE, after = setOf("promotions"), needsPrivacy = true) { promotions.prepareSplashImages() },
    StartupTask("clean_temp_files", StartupStage.IDLE) { core.storage.cleanOldTempFiles() },
)
