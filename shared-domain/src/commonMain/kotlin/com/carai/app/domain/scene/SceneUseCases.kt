package com.carai.app.domain.scene

import com.carai.app.core.i18n.tr
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.core.util.PollStep
import com.carai.app.core.util.poll
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.domain.vehicle.VehicleManager

/** 场景的读、存、执行都针对当前车，并且要有控车权限 */
class SceneService(private val repo: SceneRepository, private val vehicles: VehicleManager) {
    suspend fun mine(): AppResult<List<Scene>> = vehicles.currentFor(SharePermission.CONTROL).flatMap { repo.scenes(it.vin) }

    suspend fun save(scene: Scene): AppResult<Scene> = vehicles.currentFor(SharePermission.CONTROL).flatMap { car ->
        val s = scene.copy(name = scene.name.trim())
        s.error(car)?.let { AppResult.Failure(AppError.Validation(it)) } ?: repo.save(car.vin, s)
    }

    suspend fun delete(id: String): AppResult<Unit> = vehicles.currentFor(SharePermission.CONTROL).flatMap { repo.delete(it.vin, id) }

    /**
     * 执行并等到全部结束，[onProgress] 每有进展回调一次。有的步骤失败时仍返回成功，看 [SceneRun.failed]。
     * [Scene.warnings] 不为空时，确认和身份验证由调用方先完成。等待期间离开页面不影响执行。
     */
    suspend fun run(scene: Scene, onProgress: (SceneRun) -> Unit = {}): AppResult<SceneRun> =
        vehicles.currentFor(SharePermission.CONTROL).flatMap { car ->
            repo.run(car.vin, scene.id).flatMap { started ->
                onProgress(started)
                poll(intervalMs = 1_000, timeoutMs = 30_000L * scene.actions.size.coerceAtLeast(1), timeoutMessage = tr("车辆响应超时，请稍后查看车况", "The vehicle didn't respond in time. Check its status later.")) {
                    when (val r = repo.runResult(car.vin, started.id)) {
                        is AppResult.Failure -> PollStep.Fail(r.error)
                        is AppResult.Success -> { onProgress(r.value); if (r.value.finished) PollStep.Done(r.value) else PollStep.Continue }
                    }
                }
            }.also { vehicles.refreshStatus() }
        }
}
