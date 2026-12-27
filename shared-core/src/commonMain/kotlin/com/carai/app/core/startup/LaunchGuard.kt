package com.carai.app.core.startup

import com.carai.app.core.log.Logger
import com.carai.app.core.storage.FileSystem
import com.carai.app.core.storage.Paths
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 这次怎么启动。连续失败越多，排除的东西越多 */
enum class LaunchMode {
    NORMAL,
    /** 连续失败 [LaunchGuard.SUSPECT] 次：怀疑是远程配置，改用上次验证过的 */
    VERIFIED_CONFIG,
    /** 连续失败 [LaunchGuard.UNSAFE] 次：只执行必要的启动任务，配置全用内置默认值，主页换成最小首页 */
    SAFE,
}

/**
 * 发现「一打开就崩溃」并逐步退回到能用的状态。只看启动是否成功，不清理任何数据。
 *
 * 判断依据是一个小文件，内容是「包括这次在内，连续几次没有启动成功」：
 * - 宿主在进程最开始、初始化任何 SDK 之前加一（三端的 CrashCatcher）；
 * - 初始化完成后还原。打开界面后再次加一，首页显示 10 秒还正常就清零；
 * - 用户没等到就切到后台或划掉，不算失败，还原成之前的次数。
 * 所以后台被拉起、系统回收、用户退出一次都不会误判。
 */
class LaunchGuard(private val files: FileSystem, private val appVersion: () -> String) {
    private val log = Logger("LaunchGuard")
    private val path by lazy { Paths.join(files.filesDir, FILE) }
    private val _mode = MutableStateFlow(LaunchMode.NORMAL)
    val mode: StateFlow<LaunchMode> = _mode.asStateFlow()

    /** 这次之前连续失败了几次 */
    var failures = 0
        private set
    private var pending = false
    private var crashed = false

    /** 共享层开始初始化时调用一次 */
    fun begin() {
        val count = files.readText(path)?.trim()?.toIntOrNull() ?: 1
        // 装了新版本，之前的失败不再算数
        failures = if (files.readText(path + VERSION) != appVersion()) 0 else (count - 1).coerceAtLeast(0)
        files.writeText(path + VERSION, appVersion())
        write(failures + 1)
        _mode.value = when {
            failures >= UNSAFE -> LaunchMode.SAFE
            failures >= SUSPECT -> LaunchMode.VERIFIED_CONFIG
            else -> LaunchMode.NORMAL
        }
        if (failures > 0) log.w("连续 $failures 次启动失败，这次 ${_mode.value}")
    }

    /** 共享层初始化完成。后台拉起到这里就算成功，次数还原 */
    fun ready() = write(failures)

    /** 用户打开了界面，开始观察 */
    fun opened() {
        if (pending) return
        pending = true
        write(failures + 1)
    }

    /**
     * 首页显示了一段时间。返回这次启动算不算成功：中途切到后台、页面出过异常的都不算，「启动成功后做的事」只在 true 时做。
     * 安全模式里的正常不能说明问题已经消失，下次先用验证过的配置试
     */
    fun healthy(): Boolean {
        if (!pending || crashed) return false
        pending = false
        failures = if (_mode.value == LaunchMode.SAFE) SUSPECT else 0
        write(failures)
        return true
    }

    /** 还没观察完用户就离开了，不算成功也不算失败；回来后不再继续观察 */
    fun left() {
        if (!pending || crashed) return
        pending = false
        write(failures)
    }

    /** 观察期内页面崩溃、进程还在：离开也算失败 */
    fun crashed() { if (pending) crashed = true }

    /** 用户在最小首页选择恢复完整功能：继续观察，再出问题下次还进安全模式 */
    fun exitSafeMode() {
        if (_mode.value != LaunchMode.SAFE) return
        _mode.value = LaunchMode.NORMAL
        failures = UNSAFE - 1
        pending = false
    }

    /** 调试面板用：下次启动当作已经连续失败 [times] 次 */
    fun simulate(times: Int) = write(times)

    private fun write(count: Int) { files.writeText(path, count.toString()) }

    companion object {
        const val SUSPECT = 2
        const val UNSAFE = 3
        /** 显示首页后观察多久 */
        const val HEALTHY_AFTER_MS = 10_000L
        /** 三端宿主写同一个相对路径（filesDir 下），见 docs/modules/startup.md */
        const val FILE = "launch/failures"
        private const val VERSION = ".version"
    }
}
