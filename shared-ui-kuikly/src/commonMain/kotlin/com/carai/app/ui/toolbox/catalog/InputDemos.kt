package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.form.Rules
import com.carai.app.core.form.firstError
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Formats
import com.carai.app.core.util.InputFilters
import com.carai.app.core.util.Money
import com.carai.app.uikit.components.AmountField
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCalendar
import com.carai.app.uikit.components.AppCheckbox
import com.carai.app.uikit.components.AppDivider
import com.carai.app.uikit.components.AppFab
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.AppSlider
import com.carai.app.uikit.components.AppSwitch
import com.carai.app.uikit.components.AppTextArea
import com.carai.app.uikit.components.AppTextField
import com.carai.app.uikit.components.AppToggleButton
import com.carai.app.uikit.components.ButtonGroup
import com.carai.app.uikit.components.ButtonGroupItem
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.CascadePickerSheet
import com.carai.app.uikit.components.CheckboxGroup
import com.carai.app.uikit.components.Chip
import com.carai.app.uikit.components.ChipGroup
import com.carai.app.uikit.components.CityPickerSheet
import com.carai.app.uikit.components.CodeInput
import com.carai.app.uikit.components.CountdownButton
import com.carai.app.uikit.components.DatePickerSheet
import com.carai.app.uikit.components.DateRangePickerSheet
import com.carai.app.uikit.components.DateTimePickerSheet
import com.carai.app.uikit.components.FilterBar
import com.carai.app.uikit.components.FilterMenu
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.MultiTextPickerSheet
import com.carai.app.uikit.components.PickerNode
import com.carai.app.uikit.components.RadioGroup
import com.carai.app.uikit.components.RangeSlider
import com.carai.app.uikit.components.RatingBar
import com.carai.app.uikit.components.SearchBar
import com.carai.app.uikit.components.SegmentedControl
import com.carai.app.uikit.components.Stepper
import com.carai.app.uikit.components.SwitchItem
import com.carai.app.uikit.components.TextPickerSheet
import com.carai.app.uikit.components.TimePickerSheet
import com.carai.app.uikit.components.WheelPicker
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ExperimentalLayoutApi
import com.tencent.kuikly.compose.foundation.layout.FlowRow
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.foundation.text.maxLength
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.input.KeyboardType
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** 输入与控件 */
internal val inputDemos = DemoGroup("输入与控件", listOf(
    ComponentDemo(
        "button", "按钮", "AppButton", AppIcons.CURSOR, "五种层级、三档尺寸；一屏最多一个主按钮",
        code = "AppButton(\"提交\", Modifier.fillMaxWidth(), loading = submitting) { submit() }\nAppButton(\"取消\", variant = ButtonVariant.Secondary, size = ButtonSize.Medium) { }",
    ) { ButtonDemo() },
    ComponentDemo(
        "icon_button", "图标按钮", "IconButton / Fab", AppIcons.ADD, "仅图标按钮、悬浮按钮、按钮组",
        code = "AppIconButton(AppIcons.SHARE, \"分享\") { share() }\nAppFab(AppIcons.ADD, \"发帖\", text = \"发帖\", expanded = !scrolling) { }",
    ) { IconButtonDemo() },
    ComponentDemo(
        "text_field", "输入框", "AppTextField", AppIcons.TEXT, "单行、多行、金额",
        code = "AppTextField(phone, { phone = InputFilters.digits(it) }, \"请输入手机号\",\n    label = \"手机号\", keyboardType = KeyboardType.Phone, maxLength = 11, error = error)",
    ) { TextFieldDemo() },
    ComponentDemo(
        "code_input", "验证码", "CodeInput", AppIcons.HASH, "分格验证码、支付密码、获取验证码倒计时",
        code = "CodeInput(code, { code = it; wrong = false }, error = wrong) { verify(it) }",
    ) { CodeInputDemo() },
    ComponentDemo(
        "search", "搜索框", "SearchBar", AppIcons.SEARCH, "可输入、假搜索框、取消按钮",
        code = "SearchBar(q, { q = it }, onSearch = { search(it) }, onCancel = { q = \"\" })",
    ) { SearchDemo() },
    ComponentDemo(
        "switch", "开关", "AppSwitch", AppIcons.SLIDERS, "开关、设置项、状态按钮",
        code = "SwitchItem(\"高温保护\", on, { on = it }, loading = saving)",
    ) { SwitchDemo() },
    ComponentDemo(
        "checkbox", "单选 / 多选", "Radio / Checkbox", AppIcons.SUCCESS, "全选与半选、描述、上限",
        code = "CheckboxGroup(options, selected, { selected = it }, selectAllText = \"全选\")\nRadioGroup(options, index, { index = it }, horizontal = true)",
    ) { ChoiceDemo() },
    ComponentDemo(
        "chips", "标签选择", "Chip / Segment", AppIcons.LAYERS, "胶囊标签、分段选择器",
        code = "ChipGroup(options, selected, { selected = it }, multiSelect = true)\nSegmentedControl(options, index, Modifier.fillMaxWidth()) { index = it }",
    ) { ChipDemo() },
    ComponentDemo(
        "filter", "下拉筛选", "FilterBar", AppIcons.FILTER, "多个条件的下拉筛选，包住下面的列表",
        code = "FilterBar(menus, filters, { filters = it }, Modifier.weight(1f)) { PagingList(...) }",
    ) { FilterDemo() },
    ComponentDemo(
        "slider", "滑块", "AppSlider", AppIcons.SLIDERS, "连续、档位、区间",
        code = "AppSlider(volume, { volume = it }, range = 0f..100f, valueLabel = { \"\${it.roundToInt()}%\" })\nRangeSlider(price, { price = it }, range = 0f..50f)",
    ) { SliderDemo() },
    ComponentDemo(
        "stepper", "步进器 / 评分", "Stepper / Rating", AppIcons.STAR, "长按连续加减；半星与滑动打分",
        code = "Stepper(count, { count = it }, min = 1.0, max = 99.0)\nRatingBar(score, onRate = { score = it }, allowHalf = true)",
    ) { StepperDemo() },
    ComponentDemo(
        "picker", "选择器", "Picker", AppIcons.CLOCK, "日期、时间、单列、多列、联动、城市",
        code = "DatePickerSheet(show, date, onDismiss = { show = false }) { date = it; show = false }",
    ) { PickerDemo() },
    ComponentDemo(
        "calendar", "日历", "Calendar", AppIcons.CALENDAR, "内嵌月历、日期区间",
        code = "DateRangePickerSheet(show, onDismiss = { show = false }, min = today, max = in90Days) { from, to -> }",
    ) { CalendarDemo() },
    ComponentDemo(
        "uploader", "上传", "Uploader", AppIcons.UPLOAD, "进度、排队、失败重试、删除、上限",
        code = "val photos = rememberUploaderState(maxCount = 6) { path, progress -> upload(path, progress) }\nUploader(photos) { pickImages() }",
    ) { UploaderDemo() },
    ComponentDemo(
        "form", "表单", "AppForm", AppIcons.ORDER, "预约试驾：校验、联动、异步校验、定位错误",
        code = "class MyForm : AppFormState() {\n    val name = field(\"\", Rules.required(\"请输入姓名\"), Rules.length(2, 20))\n}\nval form = remember { MyForm() }\nAppForm { FormTextItem(\"姓名\", form.name, \"请输入\") }\nif (form.validate()) submit()",
    ) { TestDriveFormDemo() },
))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DemoRow(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) { content() }
}

@Composable
internal fun DemoValue(text: String) = Text(text, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))

@Composable
private fun ButtonDemo() {
    DemoSection("层级") {
        AppButton("主要按钮", Modifier.fillMaxWidth()) {}
        AppButton("次要按钮", Modifier.fillMaxWidth(), ButtonVariant.Secondary) {}
        AppButton("描边按钮", Modifier.fillMaxWidth(), ButtonVariant.Outline) {}
        AppButton("文字按钮", Modifier.fillMaxWidth(), ButtonVariant.Text) {}
        AppButton("危险操作", Modifier.fillMaxWidth(), ButtonVariant.Danger) {}
    }
    DemoSection("尺寸") {
        ButtonSize.entries.forEach { s ->
            Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                AppButton("主要", size = s) {}
                AppButton("次要", variant = ButtonVariant.Secondary, size = s) {}
                AppButton("描边", variant = ButtonVariant.Outline, size = s) {}
            }
        }
    }
    DemoSection("图标与胶囊形") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            AppButton("导航到店", Modifier.weight(1f), icon = AppIcons.NAVIGATE, pill = true) {}
            AppButton("查看更多", Modifier.weight(1f), ButtonVariant.Secondary, trailingIcon = AppIcons.ARROW_RIGHT, pill = true) {}
        }
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3), verticalAlignment = Alignment.CenterVertically) {
            AppButton("充电", size = ButtonSize.Medium, icon = AppIcons.CHARGE) {}
            AppButton("关注", variant = ButtonVariant.Secondary, size = ButtonSize.Small, icon = AppIcons.ADD, pill = true) {}
            AppButton("编辑", variant = ButtonVariant.Outline, size = ButtonSize.Small, icon = AppIcons.EDIT) {}
        }
    }
    DemoSection("加载与禁用") {
        var loading by remember { mutableStateOf(false) }
        LaunchedEffect(loading) { if (loading) { delay(2000); loading = false } }
        AppButton(if (loading) "提交中" else "点我加载 2 秒", Modifier.fillMaxWidth(), loading = loading) { loading = true }
        AppButton("加载中", Modifier.fillMaxWidth(), ButtonVariant.Secondary, loading = true) {}
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            AppButton("禁用", Modifier.weight(1f), enabled = false) {}
            AppButton("禁用", Modifier.weight(1f), ButtonVariant.Secondary, enabled = false) {}
            AppButton("禁用", Modifier.weight(1f), ButtonVariant.Outline, enabled = false) {}
        }
    }
}

@Composable
private fun IconButtonDemo() {
    val overlay = LocalOverlay.current
    DemoSection("图标按钮") {
        DemoRow {
            AppIconButton(AppIcons.SHARE, "分享") { overlay.toast("分享") }
            AppIconButton(AppIcons.SHARE, "分享", variant = ButtonVariant.Secondary) {}
            AppIconButton(AppIcons.SHARE, "分享", variant = ButtonVariant.Outline) {}
            AppIconButton(AppIcons.PLAY, "播放", variant = ButtonVariant.Primary) {}
            AppIconButton(AppIcons.DELETE, "删除", variant = ButtonVariant.Danger) {}
        }
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3), verticalAlignment = Alignment.CenterVertically) {
            ButtonSize.entries.forEach { AppIconButton(AppIcons.CAMERA, "拍照", variant = ButtonVariant.Secondary, size = it) {} }
            AppIconButton(AppIcons.CAMERA, "拍照", variant = ButtonVariant.Primary, loading = true) {}
            AppIconButton(AppIcons.CAMERA, "拍照", variant = ButtonVariant.Primary, enabled = false) {}
        }
    }
    DemoSection("悬浮按钮（点击收起 / 展开）") {
        var expanded by remember { mutableStateOf(true) }
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space5), verticalAlignment = Alignment.CenterVertically) {
            AppFab(AppIcons.EDIT, "发帖", text = "发帖", expanded = expanded) { expanded = !expanded }
            AppFab(AppIcons.ARROW_UP, "回到顶部", color = AppColors.cardBg, contentColor = AppColors.textPrimary) {}
        }
    }
    DemoSection("按钮组") {
        ButtonGroup(listOf(ButtonGroupItem("复制", AppIcons.COPY), ButtonGroupItem("分享", AppIcons.SHARE), ButtonGroupItem("删除", AppIcons.DELETE, enabled = false))) { overlay.toast("第 ${it + 1} 个") }
        ButtonGroup(listOf(ButtonGroupItem(icon = AppIcons.MINUS), ButtonGroupItem("100%"), ButtonGroupItem(icon = AppIcons.ADD))) {}
    }
}

@Composable
private fun TextFieldDemo() {
    var phone by remember { mutableStateOf("") }
    var touched by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("张三") }
    var pwd by remember { mutableStateOf("abc12345") }
    var mileage by remember { mutableStateOf("12800") }
    var remark by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    DemoSection("标签、图标、校验") {
        AppTextField(
            phone, { phone = InputFilters.digits(it) }, "请输入手机号", label = "手机号", required = true, prefix = "+86",
            keyboardType = KeyboardType.Phone, maxLength = 11, helper = "用于接收预约短信",
            error = if (touched) listOf(Rules.required("请输入手机号"), Rules.mobile()).firstError(phone) else null,
            onFocusChange = { if (!it) touched = true },
        )
        AppTextField(name, { name = it }, "请输入昵称", label = "昵称", icon = AppIcons.USER, maxLength = 12, showCount = true)
        AppTextField(pwd, { pwd = it }, "请输入密码", label = "密码", icon = AppIcons.LOCK, password = true)
        AppTextField(mileage, { mileage = InputFilters.digits(it) }, "0", label = "当前里程", suffix = "公里", keyboardType = KeyboardType.Number)
    }
    DemoSection("错误与禁用") {
        AppTextField("LCARA1000", {}, "17 位车架号", label = "车架号", error = "请输入 17 位车架号", trailing = { AppIcon(AppIcons.SCAN, tint = AppColors.textSecondary) })
        AppTextField("", {}, "占位文字", label = "禁用", enabled = false)
    }
    DemoSection("多行") { AppTextArea(remark, { remark = it }, "说说你的用车感受，至少 10 个字", maxLength = 200) }
    DemoSection("金额") {
        val over = (Money.yuanToCents(amount) ?: 0) > 12800
        AmountField(amount, { amount = it }, helper = "可用余额 ¥128", error = if (over) "超出可用余额" else null, trailing = { AppButton("全部", variant = ButtonVariant.Text, size = ButtonSize.Small) { amount = "128" } })
    }
}

@Composable
private fun CodeInputDemo() {
    val overlay = LocalOverlay.current
    var code by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var sms by remember { mutableStateOf("") }
    DemoSection("验证码（正确答案 123456）") {
        CodeInput(code, { code = it; wrong = false }, error = wrong) { if (it == "123456") overlay.toast("验证通过") else wrong = true }
        DemoValue(if (wrong) "验证码不正确" else "已输入 ${code.length} 位")
    }
    DemoSection("已填与错误") {
        CodeInput("8642", {}, length = 6)
        CodeInput("123455", {}, error = true)
    }
    DemoSection("支付密码") { CodeInput("1234", {}, masked = true) }
    DemoSection("输入框 + 获取验证码") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            AppTextField(sms, { sms = InputFilters.digits(it) }, "验证码", Modifier.weight(1f), maxLength = 6, keyboardType = KeyboardType.Number)
            CountdownButton(seconds = 10) { delay(600); overlay.toast("已发送"); true }
        }
    }
}

@Composable
private fun SearchDemo() {
    val overlay = LocalOverlay.current
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("露营") }
    DemoSection("输入时出现取消") { SearchBar(a, { a = it }, placeholder = "搜索帖子、话题", onSearch = { overlay.toast("搜索：$it") }, onCancel = { a = "" }) }
    DemoSection("有内容") {
        SearchBar(b, { b = it }, onSearch = { overlay.toast("搜索：$it") }, onCancel = { b = "" })
        SearchBar(b, { b = it })
    }
    DemoSection("假搜索框（点击跳搜索页）") {
        SearchBar("", {}, placeholder = "搜索车型、帖子、商品", onClick = { overlay.toast("打开搜索页") }, trailing = { AppIcon(AppIcons.SCAN, size = AppDimens.iconS, tint = AppColors.textSecondary) })
    }
}

@Composable
private fun SwitchDemo() {
    var a by remember { mutableStateOf(true) }
    var b by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var heat by remember { mutableStateOf(true) }
    var wind by remember { mutableStateOf(false) }
    LaunchedEffect(saving) { if (saving) { delay(1200); b = !b; saving = false } }
    DemoSection("基础") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space5)) {
            AppSwitch(a, { a = it })
            AppSwitch(!a, { a = !it })
            AppSwitch(true, {}, loading = true)
            AppSwitch(true, {}, enabled = false)
            AppSwitch(false, {}, enabled = false)
        }
    }
    DemoSection("设置项") {
        Column {
            SwitchItem("哨兵模式", a, { a = it })
            AppDivider()
            SwitchItem("高温保护", b, { saving = true }, description = "车内超过 40°C 时自动开启空调，等待车端确认", loading = saving)
            AppDivider()
            SwitchItem("自动驻车", true, {}, description = "行驶中不可修改", enabled = false)
        }
    }
    DemoSection("状态按钮") {
        DemoRow {
            AppToggleButton("座椅加热", heat, { heat = it }, icon = AppIcons.HEAT)
            AppToggleButton("座椅通风", wind, { wind = it }, icon = AppIcons.WIND)
            AppToggleButton("不可用", false, {}, enabled = false)
        }
    }
}

@Composable
private fun ChoiceDemo() {
    var agreed by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(setOf(0, 2)) }
    var limited by remember { mutableStateOf(setOf(1, 2)) }
    var gender by remember { mutableStateOf(0) }
    var plan by remember { mutableStateOf(1) }
    DemoSection("复选框") {
        DemoRow {
            AppCheckbox(agreed, { agreed = it }, label = "同意协议", round = true)
            AppCheckbox(true, {}, label = "选中")
            AppCheckbox(false, {}, indeterminate = true, label = "半选")
            AppCheckbox(true, {}, enabled = false, label = "禁用")
        }
    }
    DemoSection("多选组：全选 / 半选") { CheckboxGroup(listOf("更换机油", "检查刹车", "轮胎换位", "空调滤芯（缺货）"), picked, { picked = it }, selectAllText = "全选", disabled = setOf(3)) }
    DemoSection("最多选 2 项") { CheckboxGroup(listOf("续航", "智驾", "空间"), limited, { limited = it }, max = 2) }
    DemoSection("横排单选") { RadioGroup(listOf("先生", "女士", "保密"), gender, { gender = it }, horizontal = true, disabled = setOf(2)) }
    DemoSection("带描述的单选") {
        RadioGroup(listOf("立即充电", "谷时充电", "充到 80%"), plan, { plan = it }, descriptions = listOf("插枪后马上开始", "23:00 – 07:00，电价更低", "日常通勤推荐，保护电池"))
    }
}

@Composable
private fun ChipDemo() {
    var color by remember { mutableStateOf(setOf(0)) }
    var topics by remember { mutableStateOf(setOf(1, 3)) }
    var history by remember { mutableStateOf(listOf("露营", "冬季续航", "行车记录仪")) }
    var seg by remember { mutableStateOf(1) }
    var tab by remember { mutableStateOf(0) }
    DemoSection("单选") { ChipGroup(listOf("星辰银", "曜石黑", "冰川白", "极光绿（缺货）"), color, { color = it }, disabled = setOf(3)) }
    DemoSection("多选") { ChipGroup(listOf("露营", "自驾", "改装", "充电", "用车心得", "亲子"), topics, { topics = it }, multiSelect = true) }
    DemoSection("可关闭") {
        if (history.isEmpty()) DemoValue("已清空") else ChipGroup(history, emptySet(), {}, onClose = { i -> history = history.filterIndexed { j, _ -> j != i } })
        Chip("仅看有货", selected = true, icon = AppIcons.CHECK) {}
    }
    DemoSection("分段选择器") {
        SegmentedControl(listOf("经济", "舒适", "运动"), seg, Modifier.fillMaxWidth()) { seg = it }
        SegmentedControl(listOf("日", "周", "月", "年"), tab, Modifier.width(200.dp)) { tab = it }
        SegmentedControl(listOf("禁用", "状态"), 0, Modifier.fillMaxWidth(), enabled = false) {}
    }
}

@Composable
private fun FilterDemo() {
    val menus = remember {
        listOf(
            FilterMenu("sort", "综合排序", listOf("综合排序", "价格从低到高", "价格从高到低", "销量优先")),
            FilterMenu("type", "车型", listOf("轿车", "SUV", "MPV", "跑车", "皮卡"), multiSelect = true),
            FilterMenu("energy", "能源", listOf("不限", "纯电", "增程", "插混")),
        )
    }
    var filters by remember { mutableStateOf(mapOf("type" to setOf(1))) }
    DemoSection("点开条件试试", plain = true) {
        FilterBar(menus, filters, { filters = it }, Modifier.height(420.dp).clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg)) {
            Column(Modifier.fillMaxSize().padding(AppDimens.space4), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                repeat(5) { Box(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(AppDimens.radiusSmall)).background(AppColors.subtleBg), contentAlignment = Alignment.Center) { DemoValue("列表项 ${it + 1}") } }
            }
        }
        DemoValue("当前条件：" + menus.joinToString("；") { m -> m.title + " " + (filters[m.key]?.joinToString("、") { m.options[it] } ?: "—") })
    }
}

@Composable
private fun SliderDemo() {
    var volume by remember { mutableStateOf(40f) }
    var level by remember { mutableStateOf(2f) }
    var price by remember { mutableStateOf(15f..32f) }
    var range by remember { mutableStateOf(300f..600f) }
    DemoSection("连续（拖动显示数值）") {
        AppSlider(volume, { volume = it }, range = 0f..100f, valueLabel = { "${it.roundToInt()}%" })
        DemoValue("音量 ${volume.roundToInt()}%")
    }
    DemoSection("档位") { AppSlider(level, { level = it }, range = 0f..3f, steps = 2, marks = listOf("关", "低", "中", "高")) }
    DemoSection("区间") {
        RangeSlider(price, { price = it }, range = 0f..50f, valueLabel = { "${it.roundToInt()} 万" })
        DemoValue("${price.start.roundToInt()} 万 – ${price.endInclusive.roundToInt()} 万")
        RangeSlider(range, { range = it }, range = 200f..800f, steps = 5, marks = listOf("200", "400", "600", "800km"))
    }
    DemoSection("禁用") { AppSlider(0.6f, {}, enabled = false) }
}

@Composable
private fun StepperDemo() {
    var count by remember { mutableStateOf(1.0) }
    var temp by remember { mutableStateOf(24.0) }
    var free by remember { mutableStateOf(20.0) }
    var score by remember { mutableStateOf(3.5f) }
    var whole by remember { mutableStateOf(4f) }
    DemoSection("步进器（长按连续）") {
        LabeledRow("数量") { Stepper(count, { count = it }, min = 1.0, max = 99.0) }
        LabeledRow("空调温度") { Stepper(temp, { temp = it }, min = 16.0, max = 32.0, step = 0.5, format = { Formats.temperature(it) }) }
        LabeledRow("可直接输入") { Stepper(free, { free = it }, max = 999.0, editable = true) }
        LabeledRow("禁用") { Stepper(2.0, {}, enabled = false) }
    }
    DemoSection("评分") {
        LabeledRow("整星") { RatingBar(whole, onRate = { whole = it }, size = 28.dp) }
        LabeledRow("半星，可滑动") { RatingBar(score, onRate = { score = it }, size = 28.dp, allowHalf = true) }
        LabeledRow("只读 4.3") { RatingBar(4.3f, size = AppDimens.iconS) }
    }
}

@Composable
private fun LabeledRow(label: String, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().height(AppDimens.touchTarget), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary))
        content()
    }
}

@Composable
private fun DemoScope.PickerDemo() {
    val now = remember { graph.clock.now().toLocalDateTime(TimeZone.currentSystemDefault()) }
    val today = now.date
    var open by remember { mutableStateOf("") }
    val close = { open = "" }
    var date by remember { mutableStateOf(today) }
    var time by remember { mutableStateOf(LocalTime(22, 30)) }
    var at by remember { mutableStateOf<LocalDateTime?>(null) }
    var seat by remember { mutableStateOf(1) }
    var size by remember { mutableStateOf(listOf(1, 0)) }
    var model by remember { mutableStateOf(listOf<String>()) }
    var city by remember { mutableStateOf(listOf("广东省", "深圳市", "南山区")) }
    val seats = listOf("5 座", "6 座", "7 座")
    val sizes = listOf(listOf("S", "M", "L", "XL"), listOf("黑色", "白色", "灰色"))
    DemoSection("滚轮（内嵌）") {
        var a by remember { mutableStateOf(8) }
        WheelPicker((0..23).map { "$it 时" }, a, { a = it }, visibleCount = 5, loop = true)
        DemoValue("选中 $a 时")
    }
    DemoSection("底部面板") {
        Column {
            ListItem("日期", DateTimes.format(date), onClick = { open = "date" })
            AppDivider()
            ListItem("时间", time.toString().take(5), onClick = { open = "time" })
            AppDivider()
            ListItem("日期 + 时间（半小时一档）", at?.let { DateTimes.format(it, "MM-dd HH:mm") } ?: "请选择", onClick = { open = "at" })
            AppDivider()
            ListItem("单列", seats[seat], onClick = { open = "seat" })
            AppDivider()
            ListItem("多列", size.mapIndexed { c, i -> sizes[c][i] }.joinToString(" / "), onClick = { open = "size" })
            AppDivider()
            ListItem("联动", model.joinToString(" ").ifEmpty { "请选择" }, onClick = { open = "model" })
            AppDivider()
            ListItem("城市", city.joinToString(" "), onClick = { open = "city" })
        }
    }
    DatePickerSheet(open == "date", date, close, min = today, max = today.plus(400, DateTimeUnit.DAY)) { date = it; close() }
    TimePickerSheet(open == "time", time, close, minuteStep = 5) { time = it; close() }
    DateTimePickerSheet(open == "at", at ?: now, now, LocalDateTime(today.plus(14, DateTimeUnit.DAY), LocalTime(18, 0)), close, "预约到店", minuteStep = 30) { at = it; close() }
    TextPickerSheet(open == "seat", seats, seat, close, "座位数") { seat = it; close() }
    MultiTextPickerSheet(open == "size", sizes, size, close, "尺码与颜色") { size = it; close() }
    CascadePickerSheet(open == "model", DemoCars, close, "选择车型", model, levels = 3) { model = it.map { n -> n.label }; close() }
    CityPickerSheet(open == "city", close, initial = city, levels = 3) { city = it.map { r -> r.name }; close() }
}

internal val DemoCars = listOf(
    PickerNode("轿车", children = listOf(PickerNode("C7", children = listOf(PickerNode("长续航版"), PickerNode("性能版"))), PickerNode("C5", children = listOf(PickerNode("标准版"))))),
    PickerNode("SUV", children = listOf(PickerNode("X9", children = listOf(PickerNode("五座版"), PickerNode("六座版"), PickerNode("行政版"))), PickerNode("X7", children = listOf(PickerNode("标准版"), PickerNode("四驱版"))))),
)

@Composable
private fun DemoScope.CalendarDemo() {
    val today = remember { DateTimes.today(clock = graph.clock) }
    var day by remember { mutableStateOf<LocalDate?>(null) }
    var open by remember { mutableStateOf(false) }
    var range by remember { mutableStateOf<Pair<LocalDate, LocalDate>?>(null) }
    DemoSection("日期区间") {
        ListItem("取车 – 还车", range?.let { "${DateTimes.format(it.first, "MM-dd")} – ${DateTimes.format(it.second, "MM-dd")}" } ?: "最多 14 天", onClick = { open = true })
    }
    DemoSection("内嵌月历（圆点 = 有行程）") {
        AppCalendar(day, { day = it }, min = today, max = today.plus(90, DateTimeUnit.DAY), today = today, marks = setOf(today.plus(3, DateTimeUnit.DAY), today.plus(5, DateTimeUnit.DAY)))
    }
    DateRangePickerSheet(open, { open = false }, today, today.plus(90, DateTimeUnit.DAY), "选择租期", range, maxDays = 14, startLabel = "取车", endLabel = "还车") { a, b -> range = a to b; open = false }
}
