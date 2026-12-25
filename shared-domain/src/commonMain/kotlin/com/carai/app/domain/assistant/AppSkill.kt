package com.carai.app.domain.assistant

import com.carai.app.core.CoreGraph
import com.carai.app.core.config.RemoteConfig
import com.carai.app.core.theme.ThemeMode
import com.carai.app.core.update.UpdateChecker
import com.carai.app.core.update.UpdateState
import com.carai.app.domain.config.Flags

/** App 自身的功能：深色模式、检查更新、介绍自己 */
class AppSkill(private val core: CoreGraph, private val config: RemoteConfig, private val updates: UpdateChecker, private val registry: AssistantRegistry) : AssistantSkill {
    override val id = "app"
    override val group = SkillGroup.APP

    override val functions = listOf(
        AssistantFunction("dark_mode_on", "打开深色模式", "把 App 界面切换为深色", FunctionRisk.LOW, listOf("打开深色模式")) {
            theme(ThemeMode.DARK, "已切换到深色模式")
        },
        AssistantFunction("dark_mode_off", "关闭深色模式", "把 App 界面切换为浅色", FunctionRisk.LOW, listOf("关闭深色模式")) {
            theme(ThemeMode.LIGHT, "已切换到浅色模式")
        },
        AssistantFunction("app_update", "检查更新", "检查 App 是否有新版本，有的话打开下载页", FunctionRisk.LOW, listOf("检查更新")) {
            val version = core.device.appVersion.ifEmpty { "-" }
            when (val s = updates.check(config[Flags.UPDATE])) {
                UpdateState.UpToDate -> AssistantReply.Text("当前 $version，已经是最新版本")
                is UpdateState.Available -> open(s.info.url, s.info.latest)
                is UpdateState.Required -> open(s.info.url, s.info.latest)
            }
        },
        AssistantFunction(HELP, "介绍功能", "用户打招呼、问你能做什么时调用", FunctionRisk.LOW, listOf("你能做什么", "你好")) {
            val groups = registry.grouped.map { (g, all) -> g to all.filter { it.name != HELP } }.filter { it.second.isNotEmpty() }
            val lines = groups.map { (g, all) -> "${g.title}：" + all.take(PER_GROUP).joinToString("、") { it.title } + if (all.size > PER_GROUP) "等" else "" }
            // 从不同分组里各挑一句，免得全是控车
            AssistantReply.Text("想做什么直接说就行，比如：\n" + lines.joinToString("\n"), groups.take(SAMPLES).map { it.second.first().examples.first() })
        },
    )

    private fun theme(mode: ThemeMode, text: String): AssistantReply {
        val old = core.theme.mode.value
        core.theme.setMode(mode)
        // 原来可能是「跟随系统」，说反过来的指令回不到那里
        return AssistantReply.Text(text) {
            if (core.theme.mode.value != mode) AssistantReply.changedSince
            else { core.theme.setMode(old); AssistantReply.Text("已恢复原来的外观") }
        }
    }

    private suspend fun open(url: String, latest: String): AssistantReply =
        if (core.system.openUrl(url)) AssistantReply.Text("发现新版本 $latest，已打开下载页") else AssistantReply.Failed("打不开下载页，请到应用商店更新")

    companion object {
        /** 介绍自己的功能，列举能做什么时要跳过它 */
        const val HELP = "help"
        private const val SAMPLES = 4
        private const val PER_GROUP = 2
    }
}
