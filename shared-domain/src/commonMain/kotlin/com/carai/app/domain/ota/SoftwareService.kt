package com.carai.app.domain.ota

import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.core.time.AppClock
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.vehicle.VehicleManager
import com.carai.app.domain.verify.Approval

/** 怎么安装 */
sealed interface InstallPlan {
    /** 装 [version] 这一个版本。[atMillis] 为 0 表示马上安装 */
    data class Once(val version: String, val atMillis: Long = 0) : InstallPlan

    /** 打开夜间自动升级：以后的新版本不再逐个确认，所以打开时就要确认 */
    data object EveryNight : InstallPlan
}

/** 准备好的安装，见 [SoftwareService.order] */
data class InstallOrder(val loginId: Long?, val vin: String, val plan: InstallPlan)

/**
 * 车辆系统升级，只有车主能用。都返回最新状态，页面直接替换。
 * 参数里的 `vin` 是页面上正显示的那辆车，中途换了车会失败。
 */
class SoftwareService(
    private val repo: VehicleSoftwareRepository,
    private val vehicles: VehicleManager,
    private val session: SessionManager,
    private val clock: AppClock,
) {
    /** 当前车的系统。发现装好了新版本就刷新车库：能用的功能会变 */
    suspend fun current(): AppResult<VehicleSoftware> = vehicles.currentOwned().flatMap { car ->
        repo.software(car.vin).also { r -> if (r is AppResult.Success && r.value.version != car.softwareVersion) vehicles.refresh() }
    }

    suspend fun download(vin: String, version: String): AppResult<VehicleSoftware> = vehicles.currentOwned(vin).flatMap { repo.download(vin, version) }

    suspend fun cancelSchedule(vin: String): AppResult<VehicleSoftware> = vehicles.currentOwned(vin).flatMap { repo.cancelSchedule(vin) }

    /** 打开要走 [order] 和 [install] */
    suspend fun turnOffAutoInstall(vin: String): AppResult<VehicleSoftware> = vehicles.currentOwned(vin).flatMap { repo.setAutoInstall(vin, false) }

    /** 准备安装：固定是哪次登录、哪辆车、装什么。给用户确认的和最后执行的都是它 */
    suspend fun order(vin: String, plan: InstallPlan): AppResult<InstallOrder> = vehicles.currentOwned(vin).flatMap {
        if (plan is InstallPlan.Once && plan.atMillis != 0L && plan.atMillis <= clock.nowMillis()) AppResult.Failure(AppError.Validation(i18n("ota_install_time_past")))
        else AppResult.Success(InstallOrder(session.loginId, vin, plan))
    }

    /** 准备之后换了车、换了登录，或没有有效的 [approval]，都不会安装 */
    suspend fun install(order: InstallOrder, approval: Approval): AppResult<VehicleSoftware> = order(order.vin, order.plan).flatMap { now ->
        if (now != order || !approval.covers(order, clock.nowMillis())) AppResult.Failure(AppError.Validation(i18n("vehicle_confirm_outdated")))
        else when (val plan = order.plan) {
            is InstallPlan.Once -> repo.install(order.vin, plan.version, plan.atMillis)
            InstallPlan.EveryNight -> repo.setAutoInstall(order.vin, true)
        }
    }
}
