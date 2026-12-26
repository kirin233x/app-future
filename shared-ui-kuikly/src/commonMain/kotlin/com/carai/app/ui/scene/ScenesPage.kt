package com.carai.app.ui.scene

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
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
            if (running != null) { overlay.toast(i18n("scene_scene_busy")); return@launch }
            if (scene.warnings.isNotEmpty() || ask) {
                val detail = scene.warnings.ifEmpty { listOf(scene.actions.joinToString(i18n("common_list_separator")) { it.label }) }.joinToString("\n")
                if (!overlay.confirm(i18n("scene_confirm_run", scene.name), detail, confirmText = i18n("scene_run"))) return@launch
            }
            if (scene.warnings.isNotEmpty()) {
                val auth = graph.core.biometric.authenticateIfEnrolled(i18n("scene_verify_to_run", scene.name))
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
                if (r.failed.isEmpty()) overlay.toastSuccess(i18n("scene_scene_done", scene.name))
                else overlay.confirm(i18n("scene_steps_failed", r.failed.size), r.failed.joinToString("\n") { i18n("scene_step_failure", it.action.label, it.message.ifEmpty { i18n("scene_no_response") }) }, confirmText = i18n("common_got_it"))
            }.onFailure { overlay.toast(it.userMessage) }
        }

        // 参数来自外部链接，不可信：必须由用户确认，而且只问一次
        var asked by remember { mutableStateOf(false) }
        LaunchedEffect(list.value) {
            val mine = list.value ?: return@LaunchedEffect
            val id = params.optString("run")
            if (asked || id.isEmpty()) return@LaunchedEffect
            asked = true
            mine.firstOrNull { it.id == id }?.let { run(it, ask = true) } ?: overlay.toast(i18n("scene_scene_deleted"))
        }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("common_scenes"), topInset)
            Box(Modifier.weight(1f)) {
                StateView(list.loadState, onRetry = list::reload) {
                    val mine = list.value.orEmpty()
                    val car = graph.vehicles.garage.value.current
                    val templates = remember(mine, car) { car?.let { SceneTemplates.forVehicle(it, mine) }.orEmpty() }
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (mine.isEmpty()) item(key = "empty") { AppCard { HintText(i18n("scene_no_scenes")) } }
                        items(mine, key = { it.id }) { s ->
                            SceneCard(s, onClick = { edit(mapOf("id" to s.id)) }) {
                                val mineRunning = running?.takeIf { it.first == s.id }
                                AppButton(i18n("scene_run"), size = ButtonSize.Small, pill = true, loading = mineRunning != null) { run(s) }
                                mineRunning?.second?.let { HintText("${it.doneCount} / ${it.steps.size}") }
                            }
                        }
                        if (templates.isNotEmpty()) {
                            item(key = "templates") { SubHeader(i18n("scene_suggested")) }
                            items(templates, key = { "template_${it.name}" }) { t ->
                                SceneCard(t, onClick = null) {
                                    AppButton(i18n("scene_add"), size = ButtonSize.Small, pill = true, variant = ButtonVariant.Secondary) { edit(mapOf("template" to t.name)) }
                                }
                            }
                        }
                    }
                }
            }
            if (list.value != null) BottomActionBar(bottomInset) { AppButton(i18n("scene_new_scene"), Modifier.fillMaxWidth(), icon = AppIcons.ADD) { edit(emptyMap()) } }
        }
    }

    @Composable
    private fun SceneCard(s: Scene, onClick: (() -> Unit)?, action: @Composable () -> Unit) {
        AppCard(s.name, subtitle = s.actions.joinToString(i18n("common_list_separator")) { it.label }, onClick = onClick) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                HintText(scheduleText(s), Modifier.weight(1f))
                action()
            }
        }
    }

    private fun scheduleText(s: Scene): String {
        val schedule = s.schedule ?: return i18n("scene_run_manually")
        return if (schedule.enabled) i18n("scene_runs_at", schedule.daysText, minuteText(schedule.minute)) else i18n("scene_schedule_off")
    }
}
