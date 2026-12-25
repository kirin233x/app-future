package com.carai.app.domain.scene

import com.carai.app.core.result.AppResult
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionParam
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.router.AgreementRequired
import com.carai.app.domain.router.LoginRequired
import com.carai.app.domain.router.VehicleRequired

/** 助手执行用车场景：「执行上班出发场景」 */
class SceneSkill(private val scenes: SceneService) : AssistantSkill {
    override val id = "scene"
    override val group = SkillGroup.VEHICLE
    override val functions = listOf(
        AssistantFunction(
            name = "scene_run", title = "执行用车场景", risk = FunctionRisk.LOW,
            description = "执行用户自己设置的用车场景（一组控车操作）。只在用户说了场景名字时使用",
            examples = listOf("执行上班出发场景"), openers = listOf("执行用车场景", "执行场景"),
            params = listOf(FunctionParam("name", "场景的名字", required = true, ask = "想执行哪个场景？说名字就行")),
            patterns = listOf("执行{name}场景", "打开{name}场景", "启动{name}场景", "开启{name}场景", "运行{name}场景", "执行场景{name}"),
            requires = setOf(LoginRequired, AgreementRequired(Agreements.CAR_CONTROL), VehicleRequired), immediate = true,
        ) { run(it.arg("name").orEmpty()) },
    )

    private suspend fun run(said: String): AssistantReply {
        val all = when (val r = scenes.mine()) {
            is AppResult.Failure -> return AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> r.value
        }
        val name = said.removeSuffix("场景")
        val scene = all.firstOrNull { it.name == name } ?: all.filter { name in it.name || it.name in name }.singleOrNull()
            ?: return if (all.isEmpty()) AssistantReply.Open(PAGE, "你还没有设置用车场景，先加一个吧")
            else AssistantReply.Text("没有找到「$name」，你有这些场景", all.take(MAX_CHOICES).map { "执行${it.name}场景" })
        // 确认和身份验证在页面上做，不在这里绕过
        if (scene.warnings.isNotEmpty()) return AssistantReply.Open(PAGE, "「${scene.name}」里有需要你确认的操作，请在这里点执行")
        return when (val r = scenes.run(scene)) {
            is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
            is AppResult.Success -> r.value.failed.let { failed ->
                if (failed.isEmpty()) AssistantReply.Text("「${scene.name}」已执行：${scene.actions.joinToString("、") { it.label }}")
                else AssistantReply.Failed("「${scene.name}」有 ${failed.size} 步没成功：" + failed.joinToString("；") { "${it.action.label}，${it.message.ifEmpty { "原因未知" }}" })
            }
        }
    }

    private companion object {
        const val PAGE = "scenes"
        const val MAX_CHOICES = 4
    }
}
