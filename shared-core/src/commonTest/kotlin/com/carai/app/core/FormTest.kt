package com.carai.app.core

import com.carai.app.core.form.FormModel
import com.carai.app.core.form.Rules
import com.carai.app.core.form.firstError
import com.carai.app.core.time.YearMonth
import com.carai.app.core.util.InputFilters
import com.carai.app.core.util.Money
import com.carai.app.core.util.Validators
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FormTest {
    @Test
    fun plate() {
        listOf("粤B12345", "京A8K9L2", "粤BD12345", "沪AF00001", "粤B12345D", "粤b12345", "粤Z1234港").forEach { assertTrue(Validators.isPlate(it), it) }
        listOf("", "B12345", "粤B1234", "粤O12345", "粤BI2345", "粤B123456", "粤I12345").forEach { assertFalse(Validators.isPlate(it), it) }
    }

    @Test
    fun vinAndIdCard() {
        assertTrue(Validators.isVin("1M8GDM9AXKP042788", strict = true))
        assertFalse(Validators.isVin("1M8GDM9A0KP042788", strict = true))
        assertTrue(Validators.isVin("lcara100000000009"))
        assertFalse(Validators.isVin("LCARA10000000000O"))
        assertTrue(Validators.isIdCard("11010519491231002X"))
        assertTrue(Validators.isIdCard("11010519491231002x"))
        assertFalse(Validators.isIdCard("110105194912310021"))
        assertFalse(Validators.isIdCard("110105194913310021"))
    }

    @Test
    fun optionalValuesPassUnlessRequired() {
        listOf(Rules.mobile(), Rules.email(), Rules.length(2, 4), Rules.number(1.0), Rules.idCard()).forEach { assertNull(it.check("")) }
        assertEquals("必填", listOf(Rules.required("必填"), Rules.mobile()).firstError(" "))
        assertEquals("请输入正确的手机号", listOf(Rules.required("必填"), Rules.mobile()).firstError("123"))
        assertNotNull(Rules.required().check(null))
        assertNotNull(Rules.required().check(emptyList<Int>()))
        assertNull(Rules.required().check(0))
    }

    @Test
    fun ruleMessages() {
        assertEquals("长度为 2–4 个字", Rules.length(2, 4).check("一"))
        assertEquals("不能大于 7.5", Rules.number(max = 7.5).check("8"))
        assertEquals("不能小于 1", Rules.number(min = 1.0).check("0.5"))
        assertEquals("请输入数字", Rules.number().check("abc"))
        assertEquals("最多选择 1 项", Rules.count(max = 1).check(listOf(1, 2)))
        assertNotNull(Rules.checked().check(false))
    }

    private class SignUp(val taken: Set<String> = emptySet()) : FormModel() {
        var asyncCalls = 0
        val name = field("", Rules.required("请输入姓名"), Rules.length(2, 10), async = { asyncCalls++; if (it in taken) "已被占用" else null })
        val password = field("", Rules.required("请输入密码"))
        val confirm = field("", Rules.required("请再次输入"), Rules.sameAs { password.value })
        val invoice = field(false)
        val company = field("", Rules.required("请输入公司"), enabled = { invoice.value })
    }

    @Test
    fun errorShowsAfterBlurThenLive() {
        val f = SignUp()
        f.name.value = "一"
        assertNull(f.name.error)
        assertNotNull(f.name.pendingError)
        f.name.onBlur()
        assertEquals("长度为 2–10 个字", f.name.error)
        f.name.value = "一二"
        assertNull(f.name.error)
        assertTrue(f.name.isRequired)
        assertFalse(f.invoice.isRequired)
    }

    @Test
    fun validateFindsFirstInvalidAndSkipsAsync() = runTest {
        val f = SignUp()
        f.name.value = "张三"
        f.password.value = "abc"
        f.confirm.value = "abd"
        assertFalse(f.validate())
        assertSame(f.confirm, f.firstInvalid)
        assertEquals("两次输入不一致", f.confirm.error)
        assertEquals(1, f.failedCount)
        assertEquals(0, f.asyncCalls)
        f.confirm.value = "abc"
        assertTrue(f.isValid)
        assertTrue(f.validate())
        assertEquals(1, f.asyncCalls)
        assertNull(f.firstInvalid)
    }

    @Test
    fun conditionalFieldAndDirtyAndReset() = runTest {
        val f = SignUp()
        assertFalse(f.isDirty)
        f.name.load("张三")
        assertFalse(f.isDirty)
        f.password.value = "1"; f.confirm.value = "1"
        assertTrue(f.isDirty)
        assertTrue(f.validate())
        f.invoice.value = true
        assertFalse(f.validate())
        assertSame(f.company, f.firstInvalid)
        f.reset()
        assertEquals("张三", f.name.value)
        assertFalse(f.isDirty)
        assertNull(f.company.error)
    }

    @Test
    fun asyncErrorClearsOnEdit() = runTest {
        val f = SignUp(taken = setOf("张三"))
        f.name.value = "张三"; f.password.value = "1"; f.confirm.value = "1"
        assertFalse(f.validate())
        assertEquals("已被占用", f.name.error)
        f.name.value = "李四"
        assertNull(f.name.error)
        f.name.setError("服务端拒绝")
        assertEquals("服务端拒绝", f.name.error)
    }

    @Test
    fun inputFiltersAndMoney() {
        assertEquals("0.5", InputFilters.decimal(".5"))
        assertEquals("12.34", InputFilters.decimal("012.3.45"))
        assertEquals("0", InputFilters.decimal("00"))
        assertEquals("", InputFilters.decimal("a"))
        assertEquals("粤B1", InputFilters.upperNoSpace(" 粤b 1"))
        assertEquals(1250, Money.yuanToCents("12.5"))
        assertEquals(1205, Money.yuanToCents("12.05"))
        assertNull(Money.yuanToCents(""))
        assertNull(Money.yuanToCents("."))
        assertNull(Money.yuanToCents("1.2.3"))
        assertEquals("12.5", Money.centsToYuan(1250))
        assertEquals("12.05", Money.centsToYuan(1205))
        assertEquals("12", Money.centsToYuan(1200))
    }

    @Test
    fun monthGrid() {
        val m = YearMonth(2026, 2)
        assertEquals(4, m.weeks().size) // 2026-02-01 是周日，28 天正好四行
        assertEquals(LocalDate(2026, 2, 1), m.weeks().first().first())
        assertEquals(5, m.weeks(mondayFirst = true).size)
        assertEquals(YearMonth(2025, 12), m.plusMonths(-2))
        assertEquals(29, YearMonth(2028, 2).days)
        assertEquals(3, YearMonth.range(LocalDate(2026, 12, 23), LocalDate(2027, 2, 1)).size)
    }
}
