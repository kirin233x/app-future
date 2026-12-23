package com.carai.app.core.router

/**
 * 页面跳转的底层通道（SPI）：把指令交给宿主，由宿主一次性操作原生页面栈（中间页不逐个闪过）。
 * 生产实现 ChannelNavigator → KRSystemModule.navigate（协议见 docs/modules/bridge.md）。
 * 宿主在栈变化后（含系统返回键、手势返回）回报，见 [AppRouter.onHostStack]。
 */
fun interface Navigator {
    fun navigate(command: NavCommand)
}

/** 单测用：记录指令；[attach] 后还会像真实宿主一样维护栈并回报 */
class RecordingNavigator : Navigator {
    val commands = mutableListOf<NavCommand>()
    /** 打开过的页面（push 与 replace） */
    val opened: List<RouteRequest>
        get() = commands.mapNotNull {
            when (it) {
                is NavCommand.Push -> RouteRequest(it.entry.page, it.entry.params, it.transition)
                is NavCommand.Replace -> RouteRequest(it.entry.page, it.entry.params, it.transition)
                else -> null
            }
        }
    val backCount: Int get() = commands.count { it is NavCommand.Back }

    /** 模拟的宿主栈 */
    var host = RouteStack()
        private set
    private var router: AppRouter? = null
    private var ack = 0

    /** [entries] 是宿主已有的页面，默认只有主页 */
    fun attach(router: AppRouter, entries: List<RouteEntry> = listOf(RouteEntry("root", router.mainPage))) {
        this.router = router
        host = RouteStack(entries)
        sync()
    }

    override fun navigate(command: NavCommand) {
        commands += command
        host = host.reduce(command)
        ack = command.seq
        sync()
    }

    /** 模拟用户手势 / 系统返回键 */
    fun userBack() {
        host = RouteStack(host.entries.dropLast(1))
        sync()
    }

    private fun sync() {
        // 宿主只知道 id 与页面名
        router?.onHostStack(ack, host.entries.map { RouteEntry(it.id, it.page) })
    }
}
