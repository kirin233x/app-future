package com.carai.app.domain.assistant

import com.carai.app.core.CoreGraph
import com.carai.app.core.result.AppResult
import com.carai.app.core.router.RouteRequirement
import com.carai.app.domain.verify.Approval
import com.carai.app.domain.verify.Approver

/** 用底座的路由与身份验证实现 [AssistantHost] */
class CoreAssistantHost(private val core: CoreGraph, private val approver: Approver) : AssistantHost {
    override fun ensure(requires: Set<RouteRequirement>): Boolean = requires.isEmpty() || core.router.ensure(*requires.toTypedArray())

    override fun open(page: String, params: Map<String, String>): Boolean = core.router.push(page, params)

    override suspend fun approve(target: Any, reason: String): AppResult<Approval> = approver.approve(target, reason)
}
