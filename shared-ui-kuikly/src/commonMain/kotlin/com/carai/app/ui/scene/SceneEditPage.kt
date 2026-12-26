package com.carai.app.ui.scene

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Formats
import com.carai.app.domain.scene.Scene
import com.carai.app.domain.scene.SceneAction
import com.carai.app.domain.scene.SceneSchedule
import com.carai.app.domain.scene.SceneTemplates
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.supports
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.car.icon
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.minuteText
import com.carai.app.ui.common.minuteToTime
import com.carai.app.ui.common.rememberLeaveGuard
import com.carai.app.ui.router.DesktopShortcuts
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.AppTextField
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.Chip
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Stepper
import com.carai.app.uikit.components.SwitchItem
import com.carai.app.uikit.components.TimePickerSheet
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** 新建 / 修改场景。参数：id 修改已有的；template 用推荐场景的名字开头；都不传为空白。有改动时把 true 交回上一页 */
@Page(Pages.SCENE_EDIT)
internal class SceneEditPage : AppPage() {
    @Composable
    override fun Content() {
        val id = params.optString("id")
        val template = params.optString("template")
        val saved = rememberResource(id) {
            graph.car.scenes.mine().flatMap { mine ->
                if (id.isNotEmpty()) mine.firstOrNull { it.id == id }?.let { AppResult.Success(it) } ?: AppResult.Failure(AppError.Validation(i18n("scene_scene_deleted")))
                else AppResult.Success(graph.vehicles.garage.value.current?.let { car -> SceneTemplates.forVehicle(car, mine).firstOrNull { it.name == template } } ?: Scene())
            }
        }
        var dirty by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(if (id.isEmpty()) i18n("scene_new_scene") else i18n("scene_edit_scene"), topInset, onBack = rememberLeaveGuard(dirty))
            StateView(saved.loadState, onRetry = saved::reload) {
                saved.value?.let { s -> Form(s) { dirty = it } }
            }
        }
    }

    @Composable
    private fun Form(initial: Scene, onDirty: (Boolean) -> Unit) {
        val scope = rememberSafeScope()
        val overlay = LocalOverlay.current
        val isNew = initial.id.isEmpty()
        val canPin by produceState(false) { value = !isNew && graph.core.system.canPinShortcut() }
        var draft by remember { mutableStateOf(initial) }
        var picking by remember { mutableStateOf(false) }
        fun set(s: Scene) { draft = s; onDirty(s != initial) }

        fun addAction() = scope.launch {
            val car = graph.vehicles.garage.value.current ?: return@launch
            val used = draft.actions.mapNotNull { it.command }
            // 开和关只能留一个，已经选了的不再出现
            val options = ControlCommand.entries.filter { c -> car.supports(c) && c !in used && Scene.opposite(c) !in used }
            val i = overlay.actionSheet(options.map { SheetAction(it.label, icon = it.icon) }, i18n("scene_add_action")) ?: return@launch
            val command = options[i]
            set(draft.copy(actions = draft.actions + SceneAction(command, if (command == ControlCommand.AC_ON) DEFAULT_TEMPERATURE else null)))
        }

        fun save() = scope.launch {
            overlay.withLoading { graph.car.scenes.save(draft) }.onSuccess { overlay.toast(i18n("common_saved")); Router.back(true) }.onFailure { overlay.toast(it.userMessage) }
        }

        fun delete() = scope.launch {
            if (!overlay.confirm(i18n("scene_confirm_delete", initial.name), if (initial.schedule?.enabled == true) i18n("scene_delete_scene_hint") else "", confirmText = i18n("common_delete"), destructive = true)) return@launch
            overlay.withLoading { graph.car.scenes.delete(initial.id) }.onSuccess { Router.back(true) }.onFailure { overlay.toast(it.userMessage) }
        }

        Column(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.weight(1f), contentPadding = readablePadding(top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                item(key = "name") { AppCard(i18n("common_name")) { AppTextField(draft.name, { set(draft.copy(name = it)) }, i18n("scene_scene_name_hint"), maxLength = Scene.MAX_NAME) } }
                item(key = "actions") {
                    CellGroup(i18n("scene_runs_in_order")) {
                        draft.actions.forEachIndexed { i, a -> ActionRow(a, { new -> set(draft.copy(actions = draft.actions.toMutableList().also { it[i] = new })) }) { set(draft.copy(actions = draft.actions - a)) } }
                        if (draft.actions.size < Scene.MAX_ACTIONS) ListItem(i18n("scene_add_action"), icon = AppIcons.ADD, onClick = { addAction() })
                    }
                }
                item(key = "schedule") { ScheduleGroup(draft.schedule, { set(draft.copy(schedule = it)) }) { picking = true } }
                if (canPin) item(key = "pin") {
                    CellGroup(footer = i18n("scene_shortcut_hint")) {
                        ListItem(i18n("scene_add_to_home_screen"), icon = AppIcons.ADD, onClick = { scope.launch { graph.core.system.pinShortcut(DesktopShortcuts.scene(initial.id, initial.name)).onFailure { overlay.toast(it.userMessage) } } })
                    }
                }
                if (!isNew) item(key = "delete") { AppButton(i18n("scene_delete_scene"), Modifier.fillMaxWidth(), variant = ButtonVariant.Danger) { delete() } }
            }
            BottomActionBar(bottomInset) { AppButton(i18n("common_save"), Modifier.fillMaxWidth(), enabled = isNew || draft != initial) { save() } }
        }
        val schedule = draft.schedule ?: SceneSchedule()
        TimePickerSheet(picking, minuteToTime(schedule.minute), onDismiss = { picking = false }, title = i18n("scene_run_at"), minuteStep = 5) { t ->
            picking = false
            set(draft.copy(schedule = schedule.copy(minute = t.hour * 60 + t.minute)))
        }
    }

    @Composable
    private fun ActionRow(a: SceneAction, onChange: (SceneAction) -> Unit, onDelete: () -> Unit) {
        val temperature = a.temperature
        ListItem(a.command?.label ?: a.label, icon = a.command?.icon ?: AppIcons.MORE, showArrow = false, trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (a.command == ControlCommand.AC_ON && temperature != null) Stepper(temperature, { onChange(a.copy(temperature = it)) }, min = 16.0, max = 32.0, format = { Formats.temperature(it) })
                AppIconButton(AppIcons.DELETE, i18n("scene_delete_action", a.label), onClick = onDelete)
            }
        })
    }

    @Composable
    private fun ScheduleGroup(s: SceneSchedule?, onChange: (SceneSchedule?) -> Unit, onPickTime: () -> Unit) {
        val next = s?.next(graph.clock.now().toLocalDateTime(TimeZone.currentSystemDefault()))
        CellGroup(i18n("scene_schedule"), footer = if (next != null) i18n("scene_next_run", DateTimes.format(next, "MM-dd HH:mm")) else null) {
            SwitchItem(i18n("scene_run_automatically"), s?.enabled == true, { on -> onChange(if (on) (s ?: SceneSchedule()).copy(enabled = true) else null) }, description = i18n("scene_auto_run_hint"))
            if (s?.enabled == true) {
                ListItem(i18n("scene_time"), minuteText(s.minute), onClick = onPickTime)
                Column(Modifier.fillMaxWidth().padding(vertical = AppDimens.space3), verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                    HintText(if (s.days.isEmpty()) i18n("scene_choose_days") else s.daysText)
                    // 七天正好一行，不用会换行的 ChipGroup
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                        SceneSchedule.DAY_NAMES.forEachIndexed { i, name ->
                            val day = i + 1
                            Chip(name, day in s.days, Modifier.weight(1f)) { onChange(s.copy(days = (if (day in s.days) s.days - day else s.days + day).sorted())) }
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val DEFAULT_TEMPERATURE = 24.0
    }
}
