package com.carai.app.core.form

/** 一个可读写的存储格。uikit 用 Compose 状态实现，值变化时界面自动刷新；单测用 [PlainCells] */
interface Cell<T> {
    var value: T
}

interface CellFactory {
    fun <T> create(initial: T): Cell<T>
}

object PlainCells : CellFactory {
    override fun <T> create(initial: T): Cell<T> = object : Cell<T> { override var value: T = initial }
}

/**
 * 表单逻辑（不依赖 UI）。页面里继承 uikit 的 `AppFormState`，把每一项声明成属性：
 * ```
 * class ProfileForm : AppFormState() {
 *     val name = field("", Rules.required("请输入姓名"), Rules.length(2, 20))
 *     val email = field("", Rules.email())
 * }
 * ```
 * 错误什么时候出现：填写过程中不提示 → 失焦（[FormField.onBlur]）后提示 → 之后边改边更新；[validate] 时全部提示。
 */
open class FormModel(private val cells: CellFactory = PlainCells) {
    private val all = mutableListOf<FormField<*>>()
    private val firstInvalidCell = cells.create<FormField<*>?>(null)
    private val failedCell = cells.create(0)

    val fields: List<FormField<*>> get() = all

    /**
     * 声明一项，按声明顺序校验和定位错误。
     * @param async 需要请求接口的校验（重名、邀请码），所有同步规则通过后才会在 [validate] 时执行
     * @param enabled 返回 false 时跳过校验（被隐藏的联动项）
     */
    protected fun <T> field(
        initial: T,
        vararg rules: Rule<T>,
        async: (suspend (T) -> String?)? = null,
        enabled: () -> Boolean = { true },
    ): FormField<T> = FormField(initial, rules.toList(), async, enabled, cells).also { all += it }

    /** 有没有改动过（返回时提示「放弃编辑？」） */
    val isDirty: Boolean get() = all.any { it.isDirty }

    /** 同步规则是否全部通过（控制提交按钮可用；不会让错误显示出来） */
    val isValid: Boolean get() = all.all { it.pendingError == null }

    /** 上次 [validate] 时排在最前的错误项 */
    val firstInvalid: FormField<*>? get() = firstInvalidCell.value

    /** 每次校验不通过加 1，UI 监听它来滚动到 [firstInvalid] */
    val failedCount: Int get() = failedCell.value

    /** 提交前调用：显示所有错误，全部通过返回 true。同步规则有错时不会发起异步校验 */
    suspend fun validate(): Boolean {
        all.forEach { it.touch() }
        var bad = all.firstOrNull { it.pendingError != null }
        if (bad == null) all.forEach { if (!it.runAsync() && bad == null) bad = it }
        firstInvalidCell.value = bad
        if (bad != null) failedCell.value += 1
        return bad == null
    }

    /** 恢复初始值并清掉错误 */
    fun reset() {
        all.forEach { it.reset() }
        firstInvalidCell.value = null
    }
}

/** 表单里的一项 */
class FormField<T> internal constructor(
    private var initialValue: T,
    private val rules: List<Rule<T>>,
    private val async: (suspend (T) -> String?)?,
    private val enabled: () -> Boolean,
    cells: CellFactory,
) {
    private val valueCell = cells.create(initialValue)
    private val touchedCell = cells.create(false)
    private val externalCell = cells.create<String?>(null)
    private val validatingCell = cells.create(false)

    var value: T
        get() = valueCell.value
        set(v) {
            // 接口返回的错误针对的是旧值，一改就失效
            if (v != valueCell.value) externalCell.value = null
            valueCell.value = v
        }

    val isRequired: Boolean = rules.any { it is RequiredRule }
    val isDirty: Boolean get() = value != initialValue

    /** 异步校验进行中 */
    val isValidating: Boolean get() = validatingCell.value

    /** 当前值的错误，不管是否该显示 */
    val pendingError: String? get() = if (!enabled()) null else externalCell.value ?: rules.firstError(value)

    /** 应该显示给用户的错误 */
    val error: String? get() = if (touchedCell.value) pendingError else null

    fun onBlur() = touch()

    /** 接口返回的错误（如「手机号已注册」），改动后自动清除 */
    fun setError(message: String?) {
        externalCell.value = message
        if (message != null) touch()
    }

    /** 用已保存的数据回填，不算改动 */
    fun load(value: T) {
        initialValue = value
        reset()
    }

    fun reset() {
        valueCell.value = initialValue
        externalCell.value = null
        touchedCell.value = false
    }

    internal fun touch() { touchedCell.value = true }

    internal suspend fun runAsync(): Boolean {
        val check = async ?: return true
        if (!enabled()) return true
        val checking = value
        validatingCell.value = true
        try {
            val message = check(checking)
            // 等待期间用户改了内容：旧结果不能贴到新值上，视为未通过，让用户再提交一次
            if (value != checking) return false
            externalCell.value = message
            return message == null
        } finally {
            validatingCell.value = false
        }
    }
}
