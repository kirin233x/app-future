package com.carai.app.domain.assistant

import com.carai.app.core.CoreGraph
import com.carai.app.core.result.AppResult
import com.carai.app.core.router.RouteRequirement

/** 用底座的路由与生物识别实现 [AssistantHost] */
class CoreAssistantHost(private val core: CoreGraph) : AssistantHost {
    override fun ensure(requires: Set<RouteRequirement>): Boolean = requires.isEmpty() || core.router.ensure(*requires.toTypedArray())

    override fun open(page: String, params: Map<String, String>): Boolean = core.router.push(page, params)

    override suspend fun authenticate(reason: String): AppResult<Unit> =
        if (core.biometric.availability().available) core.biometric.authenticate(reason) else AppResult.Success(Unit)
}
