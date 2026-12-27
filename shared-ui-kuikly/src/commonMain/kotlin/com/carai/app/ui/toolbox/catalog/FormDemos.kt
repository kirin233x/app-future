package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.carai.app.uikit.util.rememberSafeScope
import androidx.compose.runtime.setValue
import com.carai.app.core.form.Rules
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.InputFilters
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCheckbox
import com.carai.app.uikit.components.AppForm
import com.carai.app.uikit.components.AppFormPage
import com.carai.app.uikit.components.AppFormState
import com.carai.app.uikit.components.AppSwitch
import com.carai.app.uikit.components.AppTextArea
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.CascadePickerSheet
import com.carai.app.uikit.components.ChipGroup
import com.carai.app.uikit.components.CityPickerSheet
import com.carai.app.uikit.components.DateTimePickerSheet
import com.carai.app.uikit.components.FormItem
import com.carai.app.uikit.components.FormPickerItem
import com.carai.app.uikit.components.FormTextItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.RadioGroup
import com.carai.app.uikit.components.Stepper
import com.carai.app.uikit.components.Uploader
import com.carai.app.uikit.components.UploaderState
import com.carai.app.uikit.components.rememberUploaderState
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.tencent.kuikly.compose.animation.AnimatedVisibility
import com.tencent.kuikly.compose.animation.expandVertically
import com.tencent.kuikly.compose.animation.fadeIn
import com.tencent.kuikly.compose.animation.fadeOut
import com.tencent.kuikly.compose.animation.shrinkVertically
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.foundation.text.maxLength
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.input.KeyboardType
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** 演示用的上传：第 [failEvery] 张在 60% 处失败，重试后成功 */
@Composable
private fun rememberFakeUploader(maxCount: Int, failEvery: Int): UploaderState {
    val failed = remember { mutableSetOf<String>() }
    return rememberUploaderState(maxCount, parallel = 2, onPause = {}) { path, progress ->
        val index = path.substringAfterLast('_').toInt()
        for (i in 1..10) {
            delay(180)
            progress(i / 10f)
            if (i == 6 && index % failEvery == failEvery - 1 && failed.add(path)) return@rememberUploaderState AppResult.Failure(AppError.Network("timeout"))
        }
        AppResult.Success(path)
    }
}

@Composable
internal fun UploaderDemo() {
    val overlay = LocalOverlay.current
    val state = rememberFakeUploader(maxCount = 6, failEvery = 3)
    val done = remember { UploaderDemoIds() }
    LaunchedEffect(Unit) { state.load(listOf("https://example.com/demo_a.jpg")) }
    DemoSection("上传（点添加模拟选 3 张，第 3 张会失败一次）") {
        Uploader(state, onPreview = { i -> overlay.previewImages(state.items.map { it.preview }, i) }) { state.add(done.next(3)) }
        DemoValue(
            when {
                state.isUploading -> "上传中…"
                state.hasFailed -> "有图片上传失败，点图片重试"
                else -> "已上传 ${state.urls.size} 张"
            },
        )
    }
    DemoSection("只读") { Uploader(rememberReadonlyUploader(), enabled = false) {} }
}

private class UploaderDemoIds { private var n = 0; fun next(count: Int) = List(count) { "https://example.com/demo_${n++}" } }

@Composable
private fun rememberReadonlyUploader(): UploaderState {
    val s = rememberUploaderState { path, _ -> AppResult.Success(path) }
    LaunchedEffect(Unit) { s.load(listOf("https://example.com/x1.jpg", "https://example.com/x2.jpg", "https://example.com/x3.jpg")) }
    return s
}

/** 预约试驾：所有字段和规则都在这里，界面只负责摆放 */
private class TestDriveForm : AppFormState() {
    val name = field("", Rules.required("请输入姓名"), Rules.length(2, 20))
    val gender = field(0)
    val phone = field("", Rules.required("请输入手机号"), Rules.mobile())
    val invite = field("", Rules.length(6, 6, "邀请码为 6 位"), async = { delay(800); if (it.isEmpty() || it == "888888") null else "邀请码无效（试试 888888）" })
    val model = field(emptyList<String>(), Rules.required("请选择车型"))
    val city = field(emptyList<String>(), Rules.required("请选择城市"))
    val time = field<LocalDateTime?>(null, Rules.required("请选择到店时间"))
    val people = field(1.0)
    val hasCar = field(false)
    val plate = field("", Rules.required("请输入车牌号"), Rules.plate(), enabled = { hasCar.value })
    val focus = field(emptySet<Int>(), Rules.required("请至少选择一项"), Rules.count(max = 3))
    val remark = field("", Rules.length(max = 100))
    val agreed = field(false, Rules.checked("请先阅读并同意试驾协议"))
}

@Composable
internal fun DemoScope.TestDriveFormDemo() {
    val form = remember { TestDriveForm() }
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    val photos = rememberFakeUploader(maxCount = 3, failEvery = 9)
    val ids = remember { UploaderDemoIds() }
    val now = remember { graph.clock.now().toLocalDateTime(TimeZone.currentSystemDefault()) }
    val today = now.date
    var open by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }

    // 演示页外层已经是滚动列表，这里固定高度；真实页面用 Modifier.weight(1f)
    Column(Modifier.fillMaxWidth().height(600.dp).clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.pageBg)) {
        AppFormPage(form, Modifier.weight(1f), PaddingValues(AppDimens.space3)) {
            AppForm(title = "联系人") {
                FormTextItem("姓名", form.name, "请输入真实姓名", maxLength = 20)
                FormItem("称呼", form.gender) { RadioGroup(listOf("先生", "女士"), form.gender.value, { form.gender.value = it }, horizontal = true) }
                FormTextItem("手机号", form.phone, "用于接收预约短信", filter = InputFilters::digits, keyboardType = KeyboardType.Phone, maxLength = 11)
                FormTextItem("邀请码", form.invite, "选填", filter = InputFilters::digits, keyboardType = KeyboardType.Number, maxLength = 6, divider = false)
            }
            AppForm(title = "试驾安排") {
                FormPickerItem("意向车型", form.model.value.joinToString(" "), field = form.model) { open = "model" }
                FormPickerItem("城市", form.city.value.joinToString(" "), field = form.city) { open = "city" }
                FormPickerItem("到店时间", form.time.value?.let { DateTimes.format(it, "MM月dd日 HH:mm") }.orEmpty(), field = form.time) { open = "time" }
                FormItem("同行人数", form.people) { Stepper(form.people.value, { form.people.value = it }, Modifier.align(Alignment.CenterEnd), min = 1.0, max = 4.0) }
                FormItem("已有车辆", form.hasCar, divider = form.hasCar.value) { AppSwitch(form.hasCar.value, { form.hasCar.value = it }, Modifier.align(Alignment.CenterEnd)) }
                AnimatedVisibility(form.hasCar.value, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    FormTextItem("车牌号", form.plate, "如 粤B12345", filter = InputFilters::upperNoSpace, maxLength = 8, divider = false)
                }
            }
            AppForm(title = "想重点了解") {
                FormItem("关注点", form.focus, vertical = true, helper = "最多 3 项") {
                    ChipGroup(listOf("续航", "智能驾驶", "座舱", "空间", "操控", "补能"), form.focus.value, { form.focus.value = it }, multiSelect = true)
                }
                FormItem("驾驶证照片", vertical = true) { Uploader(photos) { photos.add(ids.next(1)) } }
                FormItem("备注", form.remark, vertical = true, divider = false) { AppTextArea(form.remark.value, { form.remark.value = it }, "其他需求", maxLength = 100, minHeight = 60.dp) }
            }
            FormItem("", form.agreed, vertical = true, divider = false, required = false) {
                AppCheckbox(form.agreed.value, { form.agreed.value = it }, label = "我已阅读并同意《试驾协议》", round = true)
            }
        }
        Row(Modifier.fillMaxWidth().background(AppColors.cardBg).padding(AppDimens.space3), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            AppButton("重置", Modifier.weight(1f), ButtonVariant.Secondary, enabled = form.isDirty) { form.reset() }
            AppButton("提交预约", Modifier.weight(2f), loading = submitting) {
                scope.launch {
                    submitting = true
                    val ok = form.validate()
                    submitting = false
                    overlay.toast(if (ok) "预约成功：${form.name.value}" else form.firstInvalid?.error ?: "请检查后重试")
                }
            }
        }
    }
    CascadePickerSheet(open == "model", DemoCars, { open = "" }, "意向车型", form.model.value, levels = 2) { form.model.value = it.map { n -> n.label }; open = "" }
    CityPickerSheet(open == "city", { open = "" }, initial = form.city.value) { form.city.value = it.map { r -> r.name }.distinct(); open = "" }
    DateTimePickerSheet(open == "time", form.time.value ?: now, now, LocalDateTime(today.plus(14, DateTimeUnit.DAY), LocalTime(18, 0)), { open = "" }, "到店时间", minuteStep = 30) { form.time.value = it; open = "" }
}
