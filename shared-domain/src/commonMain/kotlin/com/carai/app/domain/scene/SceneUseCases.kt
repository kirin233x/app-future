package com.carai.app.domain.scene

import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.map
import com.carai.app.core.time.AppClock
import com.carai.app.core.util.PollStep
import com.carai.app.core.util.poll
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.domain.vehicle.VehicleManager
import com.carai.app.domain.vehicle.commandUnknown
import com.carai.app.domain.vehicle.isCommandUnknown
import com.carai.app.domain.vehicle.maybeDelivered
import com.carai.app.domain.verify.Approval

/** 准备执行的场景，见 [SceneService.order] */
data class SceneOrder(val loginId: Long?, val vin: String, val scene: Scene)

/** 场景的读、存、执行都针对当前车，并且要有控车权限 */
class SceneService(
    private val repo: SceneRepository,
    private val vehicles: VehicleManager,
    private val session: SessionManager,
    private val clock: AppClock,
) {
    suspend fun mine(): AppResult<List<Scene>> = vehicles.currentFor(SharePermission.CONTROL).flatMap { repo.scenes(it.vin) }

    suspend fun save(scene: Scene): AppResult<Scene> = vehicles.currentFor(SharePermission.CONTROL).flatMap { car ->
        val s = scene.copy(name = scene.name.trim())
        s.error(car)?.let { AppResult.Failure(AppError.Validation(it)) } ?: repo.save(car.vin, s)
    }

    suspend fun delete(id: String): AppResult<Unit> = vehicles.currentFor(SharePermission.CONTROL).flatMap { repo.delete(it.vin, id) }

    /** 准备执行：固定是哪次登录、哪辆车。给用户确认的和最后执行的都是它 */
    suspend fun order(scene: Scene): AppResult<SceneOrder> =
        vehicles.currentFor(SharePermission.CONTROL).map { SceneOrder(session.loginId, it.vin, scene) }

    /** 马上执行一个场景。[Scene.warnings] 不为空的要先走 [order] 让用户确认 */
    suspend fun run(scene: Scene, onProgress: (SceneRun) -> Unit = {}): AppResult<SceneRun> = order(scene).flatMap { run(it, null, onProgress) }

    /**
     * 执行并等到全部结束，[onProgress] 每有进展回调一次。有的步骤失败时仍返回成功，看 [SceneRun.failed]。
     * 下发时断网、一直等不到结果，返回的错误满足 [isCommandUnknown]：车可能已经执行了，不能当成失败再来一次。
     * 准备之后换了车、换了登录，或 [Scene.warnings] 不为空又没有有效的 [approval]，都不会执行。等待期间离开页面不影响执行。
     */
    suspend fun run(order: SceneOrder, approval: Approval?, onProgress: (SceneRun) -> Unit = {}): AppResult<SceneRun> =
        order(order.scene).flatMap { now ->
            if (now != order || (order.scene.warnings.isNotEmpty() && approval?.covers(order, clock.nowMillis()) != true)) AppResult.Failure(AppError.Validation(i18n("vehicle_confirm_outdated")))
            else start(order).flatMap { started ->
                onProgress(started)
                awaitResult(order, started.id, onProgress)
            }.also { if (session.loginId == order.loginId) vehicles.refreshStatus(fresh = true) }
        }

    private suspend fun start(order: SceneOrder): AppResult<SceneRun> = when (val r = repo.run(order.vin, order.scene.id)) {
        is AppResult.Failure -> if (r.error.maybeDelivered) AppResult.Failure(commandUnknown()) else r
        is AppResult.Success -> r
    }

    private suspend fun awaitResult(order: SceneOrder, runId: String, onProgress: (SceneRun) -> Unit): AppResult<SceneRun> {
        val result = poll(intervalMs = 1_000, timeoutMs = 30_000L * order.scene.actions.size.coerceAtLeast(1)) {
            // 重新登录之后，不能再用新的身份查旧的结果
            if (session.loginId != order.loginId) PollStep.Fail(AppError.Unauthorized())
            else when (val r = repo.runResult(order.vin, runId)) {
                // 查询时断一下网不代表场景失败
                is AppResult.Failure -> if (r.error.maybeDelivered) PollStep.Continue else PollStep.Fail(r.error)
                is AppResult.Success -> { onProgress(r.value); if (r.value.finished) PollStep.Done(r.value) else PollStep.Continue }
            }
        }
        return if ((result.errorOrNull() as? AppError.Platform)?.code == "timeout") AppResult.Failure(commandUnknown()) else result
    }
}
