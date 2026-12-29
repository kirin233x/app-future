package com.carai.app.domain.vehicle

import com.carai.app.core.startup.StartupStage
import com.carai.app.core.startup.StartupTask
import com.carai.app.core.storage.KvIds
import com.carai.app.domain.charging.ChargingHistoryRepository
import com.carai.app.domain.charging.ChargingHistorySkill
import com.carai.app.domain.charging.ChargingNotice
import com.carai.app.domain.charging.RemoteChargingHistoryRepository
import com.carai.app.domain.common.ModuleContext
import com.carai.app.domain.common.ModuleGraph
import com.carai.app.domain.contract.CarApi
import com.carai.app.domain.contract.MessageApi
import com.carai.app.domain.ota.RemoteVehicleSoftwareRepository
import com.carai.app.domain.ota.SoftwareService
import com.carai.app.domain.ota.VehicleSoftwareRepository
import com.carai.app.domain.report.DrivingReportRepository
import com.carai.app.domain.report.DrivingReportSkill
import com.carai.app.domain.report.RemoteDrivingReportRepository
import com.carai.app.domain.scene.RemoteSceneRepository
import com.carai.app.domain.scene.SceneRepository
import com.carai.app.domain.scene.SceneService
import com.carai.app.domain.scene.SceneSkill
import com.carai.app.domain.sentry.RemoteSentryRepository
import com.carai.app.domain.sentry.SentryRepository
import com.carai.app.domain.trip.RemoteTripRepository
import com.carai.app.domain.trip.TripRepository
import com.carai.app.domain.trip.TripSummaries
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** 爱车：车库、车况、控车、场景、哨兵、行程、充电记录、用车报告、车辆升级 */
class CarGraph(private val ctx: ModuleContext, private val messageApi: MessageApi, unlockNoticeAvailable: Flow<Boolean>) : ModuleGraph() {
    private val core = ctx.core

    /** 对外接口 */
    val api: CarApi by lazy { VehicleCarApi(vehicles, core.clock) }

    /** 车库 / 车况 / 控车指令的唯一数据源，页面里用 `graph.vehicles` */
    val vehicles by lazy {
        val repo = RemoteVehicleRepository(ctx.apiClient)
        VehicleManager(repo, ctx.session, core.cache, core.accounts, core.kv(KvIds.SETTINGS), core.clock, listOf(CloudChannel(repo) { core.network.isOnline }))
    }

    /** 查控车为什么没成功 */
    private val diagnoser by lazy { CommandDiagnoser(vehicles, ctx.session, core.clock) }

    /** 解锁连续失败的提醒，显示在爱车页和车辆控制页 */
    val unlockNotice by lazy { UnlockNoticeCenter(vehicles, ctx.session, core.accounts, core.clock, unlockNoticeAvailable) }

    /** 桌面小组件「车况」 */
    val widget by lazy { VehicleWidget(vehicles, ctx.session, core.homeWidgets, core.i18n.language, core.clock) }

    // internal：执行场景、授权、安装前的检查在下面的 Service 里，页面不能跳过它们直接调接口
    internal val sceneRepository: SceneRepository by lazy { RemoteSceneRepository(ctx.apiClient) }
    internal val vehicleShareRepository: VehicleShareRepository by lazy { RemoteVehicleShareRepository(ctx.apiClient) }
    internal val vehicleSoftwareRepository: VehicleSoftwareRepository by lazy { RemoteVehicleSoftwareRepository(ctx.apiClient) }

    /** 当前车的用车场景 */
    val scenes by lazy { SceneService(sceneRepository, vehicles, ctx.session, core.clock) }

    /** 车主把当前车授权给别人；收到的邀请在 [garageViewModel] */
    val shares by lazy { ShareService(vehicleShareRepository, vehicles, ctx.session, core.clock) }

    /** 车辆系统升级；App 自己的升级是 `graph.updates` */
    val software by lazy { SoftwareService(vehicleSoftwareRepository, vehicles, ctx.session, core.clock) }
    val sentryRepository: SentryRepository by lazy { RemoteSentryRepository(ctx.apiClient) }
    val tripRepository: TripRepository by lazy { RemoteTripRepository(ctx.apiClient) }
    val chargingHistoryRepository: ChargingHistoryRepository by lazy { RemoteChargingHistoryRepository(ctx.apiClient) }
    val drivingReportRepository: DrivingReportRepository by lazy { RemoteDrivingReportRepository(ctx.apiClient) }

    val acceptInvite get() = AcceptInviteUseCase(vehicleShareRepository, vehicles)

    fun garageViewModel(scope: CoroutineScope) = GarageViewModel(scope, vehicles, vehicleShareRepository, acceptInvite)

    override val skills get() = listOf(
        VehicleSkill(vehicles, core.clock), FeatureSkill(vehicles), DiagnosisSkill(diagnoser, core.clock), SceneSkill(scenes), ChargeSkill(vehicles),
        DrivingReportSkill(drivingReportRepository, TripSummaries(tripRepository, vehicles, core.clock), vehicles), ChargingHistorySkill(chargingHistoryRepository, vehicles, core.clock),
    )

    override val cards get() = vehicleCards

    override val webModules get() = listOf(VehicleWebModule(vehicles))

    override val startupTasks get() = listOf(
        StartupTask("car_charging_notice", StartupStage.AFTER_PAGE) { scope -> scope.launch { ChargingNotice(vehicles, messageApi, core.notifications, core.clock).run() } },
        StartupTask("car_unlock_notice", StartupStage.AFTER_PAGE) { scope -> scope.launch { unlockNotice.run() } },
        StartupTask("car_widget", StartupStage.AFTER_PAGE) { scope -> scope.launch { widget.run() } },
    )
}
