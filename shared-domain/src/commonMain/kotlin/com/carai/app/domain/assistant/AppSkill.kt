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
            core.theme.setMode(ThemeMode.DARK)
            AssistantReply.Text("已切换到深色模式", listOf("关闭深色模式"))
        },
        AssistantFunction("dark_mode_off", "关闭深色模式", "把 App 界面切换为浅色", FunctionRisk.LOW, listOf("关闭深色模式")) {
            core.theme.setMode(ThemeMode.LIGHT)
            AssistantReply.Text("已切换到浅色模式", listOf("打开深色模式"))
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
            val samples = registry.functions.filter { it.name != HELP }
            AssistantReply.Text("我能帮你：" + samples.joinToString("、") { it.title } + "。直接说就行。", samples.shuffledPick())
        },
    )

    private suspend fun open(url: String, latest: String): AssistantReply =
        if (core.system.openUrl(url)) AssistantReply.Text("发现新版本 $latest，已打开下载页") else AssistantReply.Failed("打不开下载页，请到应用商店更新")

    /** 从不同模块里各挑一句，免得全是控车 */
    private fun List<AssistantFunction>.shuffledPick() = indices.step((size / SAMPLES).coerceAtLeast(1)).take(SAMPLES).map { this[it].examples.first() }

    companion object {
        /** 介绍自己的功能，列举能做什么时要跳过它 */
        const val HELP = "help"
        private const val SAMPLES = 4
    }
}
