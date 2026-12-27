package com.carai.app.core.startup

import kotlinx.coroutines.CoroutineScope

/** 进程为什么被拉起。由宿主在对应的入口告诉共享层：`AppHost.launch("push")` */
enum class LaunchReason(val id: String) {
    /** 用户打开界面：点图标、点通知、点链接 */
    NORMAL("normal"),
    /** 后台收到推送 */
    PUSH("push"),
    /** 桌面小组件刷新 */
    WIDGET("widget"),
    /** 靠近车辆，蓝牙连接 */
    BLUETOOTH("bluetooth");

    companion object {
        fun of(id: String): LaunchReason? = entries.firstOrNull { it.id == id }
    }
}

/** 什么时候执行，越靠后越不影响打开速度。后台拉起时没有界面，后三个阶段都立即执行 */
enum class StartupStage {
    /** 进程一创建就执行，不管为什么拉起。只放所有场景都需要的：崩溃监控、系统状态 */
    PROCESS,
    /** 首页创建之前同步执行，会直接拖慢打开速度。只放「没有它首页就画不出来」的，不能联网 */
    BEFORE_PAGE,
    /** 首页第一帧画完之后 */
    AFTER_PAGE,
    /** 首页显示几秒后，一个接一个执行。预热、清理这类晚点做也没关系的 */
    IDLE,
}

/**
 * 一个启动任务。
 * ```
 * StartupTask("push", StartupStage.AFTER_PAGE, setOf(LaunchReason.NORMAL, LaunchReason.PUSH), needsPrivacy = true) { scope ->
 *     core.system.initSdk(NativeSdks.PUSH)                    // 初始化完才返回，依赖它的任务才会开始
 *     scope.launch { tokens.collect { bind(it) } }            // 一直运行的工作放进 scope，不能卡在这里不返回
 * }
 * ```
 * @param reasons 哪些原因拉起时执行。[StartupStage.PROCESS] 的任务总会执行，不看这个
 * @param after 依赖的任务名。依赖会自动带上：蓝牙任务依赖 A，那么蓝牙拉起时 A 也执行，不用给 A 也加上蓝牙
 * @param essential 安全模式（连续几次一打开就崩溃，[LaunchMode.SAFE]）下也执行。只给「没有它就没法恢复」的；[StartupStage.PROCESS] 的总会执行
 * @param needsPrivacy 要联网、采集信息或初始化第三方 SDK 时为 true，用户同意隐私协议后才执行
 */
class StartupTask(
    val name: String,
    val stage: StartupStage,
    val reasons: Set<LaunchReason> = setOf(LaunchReason.NORMAL),
    val after: Set<String> = emptySet(),
    val needsPrivacy: Boolean = false,
    val essential: Boolean = false,
    val run: suspend (scope: CoroutineScope) -> Unit,
)

enum class StartupState { DONE, FAILED, SKIPPED }

/** 一个任务的执行结果。[startMs] 从 [Startup.start] 算起；[SKIPPED][StartupState.SKIPPED] 表示依赖的任务失败了 */
data class StartupRecord(val name: String, val stage: StartupStage, val startMs: Long, val durationMs: Long, val state: StartupState)
