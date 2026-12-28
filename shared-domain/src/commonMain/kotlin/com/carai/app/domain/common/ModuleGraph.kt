package com.carai.app.domain.common

import com.carai.app.core.CoreGraph
import com.carai.app.core.env.EnvironmentManager
import com.carai.app.core.net.HttpClient
import com.carai.app.core.offline.OfflineHandler
import com.carai.app.core.startup.StartupTask
import com.carai.app.core.web.WebModule
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.genui.registry.ModuleCard
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.upload.UploadQueue
import com.carai.app.domain.upload.UploadRepository

/** 每个业务模块都能用的公共依赖。别的业务模块不在这里，要用就在自己的 [ModuleGraph] 构造函数里写明它的对外接口（`domain/contract`） */
class ModuleContext(val core: CoreGraph, val apiClient: HttpClient, val session: SessionManager, val env: EnvironmentManager, val uploads: UploadRepository, val uploadQueue: UploadQueue)

/**
 * 一个业务模块的依赖容器：自己的 Repository / UseCase / ViewModel 都登记在这里，页面里 `graph.模块.xxx`。
 * 要让助手、网页、离线队列、后台用到本模块的能力，覆盖下面对应的成员；`AppGraph` 会统一接上，不用去改它。
 */
abstract class ModuleGraph {
    /** 助手技能 */
    open val skills: List<AssistantSkill> get() = emptyList()

    /** 给助手的卡片组件，界面登记在 ui 的 `ModuleViews.cards`，见 docs/guide/ai-cookbook.md */
    open val cards: List<ModuleCard> get() = emptyList()

    /** 给网页（H5）调用的方法 */
    open val webModules: List<WebModule> get() = emptyList()

    /** 断网时排队、联网后重放的操作 */
    open val offlineHandlers: List<OfflineHandler<*>> get() = emptyList()

    /** 进程级的后台工作，任务名用 `模块_含义`。要联网的加 `needsPrivacy = true` */
    open val startupTasks: List<StartupTask> get() = emptyList()
}
