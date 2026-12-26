package com.carai.app.ui.scene

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.scene.Scene
import com.carai.app.domain.scene.SceneRun
import com.carai.app.domain.scene.SceneTemplates
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.minuteText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.SubHeader
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 用车场景：点一下执行一组操作；推荐场景可以加进来再改。参数 run：打开后询问是否执行这个场景（桌面快捷方式） */
@Page(Pages.SCENES)
internal class ScenesPage : AppPage() {
    @Composable
    override fun Content() {
        val scope = rememberSafeScope()
        val overlay = LocalOverlay.current
        val list = rememberResource { graph.car.scenes.mine() }
        var running by remember { mutableStateOf<Pair<String, SceneRun?>?>(null) }

        fun edit(params: Map<String, String>) = scope.launch {
            if (Router.pushForResult<Boolean>(Pages.SCENE_EDIT, params) == true) list.reload()
        }

        fun run(scene: Scene, ask: Boolean = false) = scope.launch {
            if (running != null) { overlay.toast("请等当前场景执行完"); return@launch }
            if (scene.warnings.isNotEmpty() || ask) {
                val detail = scene.warnings.ifEmpty { listOf(scene.actions.joinToString("、") { it.label }) }.joinToString("\n")
                if (!overlay.confirm("执行「${scene.name}」？", detail, confirmText = "执行")) return@launch
            }
            if (scene.warnings.isNotEmpty()) {
                val auth = graph.core.biometric.authenticateIfEnrolled("验证身份以执行「${scene.name}」")
                if (auth is AppResult.Failure) {
                    if (auth.error !is AppError.Cancelled) overlay.toast(auth.error.userMessage)
                    return@launch
                }
            }
            running = scene.id to null
            graph.core.tracker.click("scene_run")
            val result = graph.car.scenes.run(scene) { running = scene.id to it }
            running = null
            result.onSuccess { r ->
                if (r.failed.isEmpty()) overlay.toastSuccess("「${scene.name}」已执行")
                else overlay.confirm("有 ${r.failed.size} 步没有成功", r.failed.joinToString("\n") { "${it.action.label}：${it.message.ifEmpty { "车辆没有执行" }}" }, confirmText = "知道了")
            }.onFailure { overlay.toast(it.userMessage) }
        }

        // 参数来自外部链接，不可信：必须由用户确认，而且只问一次
        var asked by remember { mutableStateOf(false) }
        LaunchedEffect(list.value) {
            val mine = list.value ?: return@LaunchedEffect
            val id = params.optString("run")
            if (asked || id.isEmpty()) return@LaunchedEffect
            asked = true
            mine.firstOrNull { it.id == id }?.let { run(it, ask = true) } ?: overlay.toast("这个场景已经删除了")
        }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar("用车场景", topInset)
            Box(Modifier.weight(1f)) {
                StateView(list.loadState, onRetry = list::reload) {
                    val mine = list.value.orEmpty()
                    val car = graph.vehicles.garage.value.current
                    val templates = remember(mine, car) { car?.let { SceneTemplates.forVehicle(it, mine) }.orEmpty() }
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (mine.isEmpty()) item(key = "empty") { AppCard { HintText("还没有自己的场景。可以从下面的推荐里加一个，也可以新建。") } }
                        items(mine, key = { it.id }) { s ->
                            SceneCard(s, onClick = { edit(mapOf("id" to s.id)) }) {
                                val mineRunning = running?.takeIf { it.first == s.id }
                                AppButton("执行", size = ButtonSize.Small, pill = true, loading = mineRunning != null) { run(s) }
                                mineRunning?.second?.let { HintText("${it.doneCount} / ${it.steps.size}") }
                            }
                        }
                        if (templates.isNotEmpty()) {
                            item(key = "templates") { SubHeader("推荐场景") }
                            items(templates, key = { "template_${it.name}" }) { t ->
                                SceneCard(t, onClick = null) {
                                    AppButton("添加", size = ButtonSize.Small, pill = true, variant = ButtonVariant.Secondary) { edit(mapOf("template" to t.name)) }
                                }
                            }
                        }
                    }
                }
            }
            if (list.value != null) BottomActionBar(bottomInset) { AppButton("新建场景", Modifier.fillMaxWidth(), icon = AppIcons.ADD) { edit(emptyMap()) } }
        }
    }

    @Composable
    private fun SceneCard(s: Scene, onClick: (() -> Unit)?, action: @Composable () -> Unit) {
        AppCard(s.name, subtitle = s.actions.joinToString("、") { it.label }, onClick = onClick) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                HintText(scheduleText(s), Modifier.weight(1f))
                action()
            }
        }
    }

    private fun scheduleText(s: Scene): String {
        val schedule = s.schedule ?: return "手动执行"
        return if (schedule.enabled) "${schedule.daysText} ${minuteText(schedule.minute)} 自动执行" else "定时已关闭"
    }
}
