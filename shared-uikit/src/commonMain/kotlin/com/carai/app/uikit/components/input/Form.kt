package com.carai.app.uikit.components

import com.carai.app.uikit.i18n.UiStrings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.form.Cell
import com.carai.app.core.form.CellFactory
import com.carai.app.core.form.FormField
import com.carai.app.core.form.FormModel
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.plainClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxScope
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ColumnScope
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.foundation.text.maxLength
import com.tencent.kuikly.compose.material3.CircularProgressIndicator
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.focus.FocusRequester
import com.tencent.kuikly.compose.ui.focus.focusRequester
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.layout.LayoutCoordinates
import com.tencent.kuikly.compose.ui.layout.onGloballyPositioned
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.platform.LocalFocusManager
import com.tencent.kuikly.compose.ui.text.input.ImeAction
import com.tencent.kuikly.compose.ui.text.input.KeyboardType
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.roundToInt

private object ComposeCells : CellFactory {
    override fun <T> create(initial: T): Cell<T> = object : Cell<T> { override var value: T by mutableStateOf(initial) }
}

/**
 * 表单状态。把每一项声明成属性，界面直接读写，错误自动刷新；规则和提交逻辑见 core 的 [FormModel]。
 * ```
 * class ProfileForm : AppFormState() { val name = field("", Rules.required("请输入姓名")) }
 * val form = remember { ProfileForm() }
 * AppFormPage(form, Modifier.weight(1f)) { AppForm { FormTextItem("姓名", form.name, "请输入") } }
 * AppButton("提交") { scope.launch { if (form.validate()) submit() } }   // 不通过时自动滚到第一处错误
 * ```
 */
open class AppFormState : FormModel(ComposeCells) {
    internal val anchors = HashMap<FormField<*>, LayoutCoordinates>()
}

private val LocalForm = compositionLocalOf<AppFormState?> { null }

/** 表单页的滚动容器：校验不通过时滚到第一个出错的项。里面可以放多个 [AppForm] 分组和其他内容 */
@Composable
fun AppFormPage(
    form: AppFormState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(AppDimens.pagePadding),
    content: @Composable ColumnScope.() -> Unit,
) {
    val list = rememberLazyListState()
    val root = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val focus = LocalFocusManager.current
    val margin = with(LocalDensity.current) { AppDimens.space4.roundToPx() }
    LaunchedEffect(form.failedCount) {
        if (form.failedCount == 0) return@LaunchedEffect
        focus.clearFocus()
        val from = root[0]?.takeIf { it.isAttached } ?: return@LaunchedEffect
        val item = form.anchors[form.firstInvalid ?: return@LaunchedEffect]?.takeIf { it.isAttached } ?: return@LaunchedEffect
        val y = from.localPositionOf(item, Offset.Zero).y.roundToInt()
        list.animateScrollToItem(0, (y - margin).coerceAtLeast(0))
    }
    CompositionLocalProvider(LocalForm provides form) {
        LazyColumn(modifier.fillMaxWidth(), state = list, contentPadding = contentPadding) {
            item {
                Column(Modifier.fillMaxWidth().onGloballyPositioned { root[0] = it }, verticalArrangement = Arrangement.spacedBy(AppDimens.gap), content = content)
            }
        }
    }
}

/** 一组表单项：白底圆角卡片，[title] 在卡片上方。项之间的分割线由各项自己画（最后一项传 `divider = false`） */
@Composable
fun AppForm(modifier: Modifier = Modifier, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) Text(title, Modifier.padding(start = AppDimens.space1, bottom = AppDimens.space2), style = textStyle(AppFonts.caption, AppColors.textSecondary))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg).padding(horizontal = AppDimens.space4), content = content)
    }
}

/**
 * 表单的一行：左标签右内容，下方是错误。专用版本：[FormTextItem] 输入、[FormPickerItem] 点击选择；其他控件（开关、步进器、单选）放进 [content]。
 * `FormItem("性别", form.gender) { RadioGroup(…) }`
 * @param field 对应的表单字段：决定星号、错误，以及校验失败时能否定位到这里
 * @param vertical 标签在上、内容占整行（多行输入、上传、标签选择）
 */
@Composable
fun FormItem(
    label: String,
    field: FormField<*>? = null,
    modifier: Modifier = Modifier,
    required: Boolean = field?.isRequired == true,
    helper: String? = null,
    vertical: Boolean = false,
    divider: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val form = LocalForm.current
    Column(
        modifier.fillMaxWidth().let { m -> if (form != null && field != null) m.onGloballyPositioned { form.anchors[field] = it } else m }
            .let { if (onClick != null) it.plainClick(onClick = onClick) else it },
    ) {
        if (vertical) {
            Column(Modifier.fillMaxWidth().padding(vertical = AppDimens.space3)) {
                FormLabel(label, required, Modifier)
                Box(Modifier.fillMaxWidth().padding(top = AppDimens.space2), content = content)
                FieldMessage(field?.error, helper, Modifier.padding(top = AppDimens.space1))
            }
        } else {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                FormLabel(label, required, Modifier.width(LABEL_WIDTH))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart, content = content)
            }
            if (field != null || helper != null) Box(Modifier.padding(start = LABEL_WIDTH)) {
                FieldMessage(field?.error, helper, Modifier.offset(y = -AppDimens.space2))
            }
        }
        if (divider) AppDivider()
    }
}

/** 星号挂在标签左侧的留白里，必填和选填的标签左边缘仍然对齐 */
@Composable
private fun FormLabel(text: String, required: Boolean, modifier: Modifier) {
    Box(modifier) {
        if (required) Text("*", Modifier.offset(x = -AppDimens.space2), style = textStyle(AppFonts.body, AppColors.danger))
        Text(text, Modifier.padding(end = AppDimens.space2), style = textStyle())
    }
}

private val LABEL_WIDTH = 88.dp

/** 表单里的单行输入：无外框，失焦后显示错误 */
@Composable
fun FormTextItem(
    label: String,
    field: FormField<String>,
    placeholder: String,
    modifier: Modifier = Modifier,
    filter: (String) -> String = { it },
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    maxLength: Int = Int.MAX_VALUE,
    helper: String? = null,
    divider: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val requester = remember { FocusRequester() }
    FormItem(label, field, modifier, helper = helper, divider = divider, onClick = { requester.requestFocus() }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
            PlainTextField(
                field.value, { field.value = filter(it) }, Modifier.weight(1f), placeholder,
                keyboardType = keyboardType, imeAction = imeAction, maxLength = maxLength, focusRequester = requester,
                onFocusChange = { focused = it; if (!it) field.onBlur() },
            )
            if (field.isValidating) CircularProgressIndicator(Modifier.size(AppDimens.iconS), color = AppColors.brand, strokeWidth = 1.5.dp)
            if (focused && field.value.isNotEmpty()) ClearIcon { field.value = "" }
            trailing?.invoke()
        }
    }
}

/** 表单里点击后弹出选择器的一行：显示当前值或占位文字，右侧箭头 */
@Composable
fun FormPickerItem(
    label: String,
    value: String,
    placeholder: String = UiStrings.current.choose,
    field: FormField<*>? = null,
    modifier: Modifier = Modifier,
    helper: String? = null,
    divider: Boolean = true,
    onClick: () -> Unit,
) {
    val focus = LocalFocusManager.current
    // 先收键盘，否则面板会被键盘顶住
    FormItem(label, field, modifier, helper = helper, divider = divider, onClick = { focus.clearFocus(); onClick() }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(value.ifEmpty { placeholder }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = textStyle(color = if (value.isEmpty()) AppColors.textHint else AppColors.textPrimary))
            AppIcon(AppIcons.ARROW_RIGHT, size = AppDimens.iconS, tint = AppColors.textHint)
        }
    }
}
