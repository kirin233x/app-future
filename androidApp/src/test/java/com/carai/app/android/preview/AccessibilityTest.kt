package com.carai.app.android.preview

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import com.carai.app.android.KuiklyRenderActivity
import com.carai.app.android.host.PageStack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/** 读屏软件拿到的内容：真实页面 + Android 系统的无障碍接口 */
internal class AccessibilityTest : PageTest() {
    private fun open(page: String, params: String = "{}") =
        Robolectric.buildActivity(KuiklyRenderActivity::class.java, Intent().putExtra(PageStack.EXTRA_PAGE, page).putExtra(PageStack.EXTRA_PARAMS, params)).setup()

    /** 能点的都要有名称和角色；选中的 Tab 能听出来 */
    @Test
    fun everyButtonHasANameAndRole() {
        prepare()
        val pages = listOf(
            "home" to """{"tab":"car"}""", "home" to """{"tab":"community"}""", "home" to """{"tab":"mall"}""", "home" to """{"tab":"service"}""", "home" to """{"tab":"me"}""",
            "settings" to "{}", "login" to "{}", "feedback" to "{}", "message_center" to "{}", "garage" to "{}", "orders" to "{}", "cart" to "{}", "media_picker" to """{"images":9,"videos":1,"total":9}""", "post_editor" to "{}", "booking" to """{"type":"test_drive"}""", "charging_stations" to "{}",
        )
        val problems = pages.flatMap { (page, params) ->
            val controller = open(page, params)
            advance(2_600)
            val nodes = screenReaderNodes(controller.get().window.decorView)
            assertTrue("$page 没有内容", nodes.size > 3)
            if (page == "home") assertEquals("$params 选中的 Tab", 1, nodes.count { it.label.contains("已选中") && it.widthDp in 60..90 && it.heightDp == 62 })
            controller.pause().stop().destroy()
            advance(100)
            nodes.filter { it.clickable && (it.label.isBlank() || it.role !in ROLES) }.map { "$page$params $it" }
        }
        assertEquals("", problems.joinToString("\n"))
    }

    /** 控车按钮只写着「座椅加热」时，开没开、是不是正在执行都要说出来，不能只靠高亮 */
    @Test
    fun controlButtonsTellTheirState() {
        prepare()
        val controller = open("vehicle_control")
        val root = controller.get().window.decorView
        advance(2_600)
        fun seat() = screenReaderNodes(root).first { "座椅加热" in it.label && it.role == "Button" }
        assertEquals("未开启, 座椅加热", seat().label)
        val at = position(root, seat().label)
        gesture(root, at.first, at.second, at.first, at.second, 60)
        advance(300)
        assertEquals("未开启、处理中, 座椅加热", seat().label)
        // 模拟请求和轮询用真实时间，advance 推进的是虚拟时间：机器越快，固定的时长越不够
        val deadline = System.nanoTime() + 20_000_000_000
        while ("处理中" in seat().label && System.nanoTime() < deadline) advance(200)
        assertEquals("已开启, 座椅加热", seat().label)
        controller.pause().stop().destroy()
        advance(100)
    }

    /** 开关只画了 28dp 高，点在它下方 5dp 的空白处也要有反应 */
    @Test
    fun smallControlsCanBeTappedJustOutside() {
        prepare()
        val controller = open("settings")
        val root = controller.get().window.decorView
        advance(1_600)
        fun switch() = screenReaderNodes(root).first { it.label.endsWith(", 减弱动效") }.label
        assertEquals("未开启, 减弱动效", switch())
        val at = position(root, switch())
        gesture(root, at.first, at.second + 19f, at.first, at.second + 19f, 60)
        advance(600)
        assertEquals("已开启, 减弱动效", switch())
        controller.pause().stop().destroy()
        advance(100)
    }

    /** 打开弹窗时焦点移到标题，关闭后回到刚才点的按钮 */
    @Test
    fun focusFollowsTheDialog() {
        prepare()
        val manager = shadowOf(org.robolectric.RuntimeEnvironment.getApplication().getSystemService(AccessibilityManager::class.java))
        manager.setEnabled(true)
        manager.setTouchExplorationEnabled(true)
        try {
            val controller = open("component_demo", """{"id":"dialog"}""")
            val root = controller.get().window.decorView
            advance(1_600)
            fun focused() = manager.sentAccessibilityEvents.filter { it.eventType == AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED }.map { it.contentDescription?.toString() }
            gesture(root, 110f, 190f, 110f, 190f, 60)
            advance(1_200)
            assertEquals(listOf("退出登录？"), focused())
            val cancel = position(root, "取消")
            gesture(root, cancel.first, cancel.second, cancel.first, cancel.second, 60)
            advance(1_200)
            assertEquals(listOf("退出登录？", "确认"), focused())
            controller.pause().stop().destroy()
            advance(100)
        } finally {
            manager.setEnabled(false)
            manager.setTouchExplorationEnabled(false)
        }
    }

    /** 弹窗打开时，被盖住的页面读不到；关闭后恢复，焦点能回去 */
    @Test
    fun pageBehindADialogIsNotReachable() {
        prepare()
        val controller = open("component_demo", """{"id":"dialog"}""")
        val root = controller.get().window.decorView
        advance(1_600)
        fun labels() = screenReaderNodes(root).map { it.label }
        val before = labels()
        assertTrue("$before", "确认" in before && before.size > 3)
        gesture(root, 110f, 190f, 110f, 190f, 60)
        advance(1_200)
        val opened = labels()
        assertTrue("$opened", "退出登录？" in opened && "取消" in opened)
        assertEquals("还能读到弹窗下面的内容", emptyList<String>(), before.filter { it in opened && it !in DIALOG })
        val cancel = position(root, "取消")
        gesture(root, cancel.first, cancel.second, cancel.first, cancel.second, 60)
        advance(1_200)
        assertEquals(before, labels() - "已取消")
        controller.pause().stop().destroy()
        advance(100)
    }

    /** 没选中的 Tab 只是移到了屏幕外，读屏也不能读到 */
    @Test
    fun otherTabsAreNotReachable() {
        prepare()
        val controller = open("home", """{"tab":"community"}""")
        val root = controller.get().window.decorView
        advance(2_600)
        val me = screenReaderNodes(root).first { it.label.endsWith("我的") }.label
        val at = position(root, me)
        gesture(root, at.first, at.second, at.first, at.second, 60)
        advance(2_600)
        val hidden = allViews(root).filter { it.importantForAccessibility == View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
        assertTrue("社区页应该整个读不到", hidden.any { v -> allViews(v).any { it.contentDescription?.contains("推荐") == true } })
        controller.pause().stop().destroy()
        advance(100)
    }

    /** 页面打开之后才开读屏：名称、焦点也要有，不用重新打开页面 */
    @Test
    fun screenReaderTurnedOnWhileThePageIsOpen() {
        prepare()
        val manager = shadowOf(org.robolectric.RuntimeEnvironment.getApplication().getSystemService(AccessibilityManager::class.java))
        val controller = open("component_demo", """{"id":"dialog"}""")
        val root = controller.get().window.decorView
        advance(1_600)
        try {
            manager.setEnabled(true)
            manager.setTouchExplorationEnabled(true)
            advance(600)
            fun focused() = manager.sentAccessibilityEvents.filter { it.eventType == AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED }.map { it.contentDescription?.toString() }
            gesture(root, 110f, 190f, 110f, 190f, 60)
            advance(1_200)
            assertEquals(listOf("退出登录？"), focused())
            controller.pause().stop().destroy()
            advance(100)
        } finally {
            manager.setTouchExplorationEnabled(false)
            manager.setEnabled(false)
        }
    }

    private fun allViews(v: View): List<View> = listOf(v) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { allViews(g.getChildAt(it)) } } ?: emptyList())

    private companion object {
        /** 弹窗里也有同名的按钮 */
        val DIALOG = setOf("取消", "确定", "退出")
        val ROLES = setOf("Button", "CheckBox", "EditText")
    }
}

/** 读屏软件能看到的一个元素 */
data class ScreenReaderNode(val label: String, val role: String, val clickable: Boolean, val widthDp: Int, val heightDp: Int) {
    override fun toString() = "${if (clickable) "●" else "·"} [$role] ${label.ifEmpty { "〈没有名称〉" }}  ${widthDp}×$heightDp"
}

/** 按系统读屏的规则列出屏幕里的元素：有名称的，或能点的 */
fun screenReaderNodes(root: View): List<ScreenReaderNode> {
    val density = root.resources.displayMetrics.density
    val out = mutableListOf<ScreenReaderNode>()
    fun visit(v: View) {
        if (v.visibility != View.VISIBLE) return
        val at = IntArray(2).also(v::getLocationInWindow)
        val onScreen = v.width > 0 && v.height > 0 && at[0] < root.width && at[0] + v.width > 0 && at[1] < root.height && at[1] + v.height > 0
        if (onScreen && v.importantForAccessibility !in listOf(View.IMPORTANT_FOR_ACCESSIBILITY_NO, View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)) {
            val info = AccessibilityNodeInfo.obtain().also(v::onInitializeAccessibilityNodeInfo)
            val label = (info.contentDescription ?: info.text)?.toString().orEmpty()
            if (label.isNotEmpty() || info.isClickable) {
                out += ScreenReaderNode(label, info.className?.toString().orEmpty().substringAfterLast('.'), info.isClickable, (v.width / density).toInt(), (v.height / density).toInt())
            }
        }
        if (v.importantForAccessibility == View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS) return
        if (v is ViewGroup) (0 until v.childCount).forEach { visit(v.getChildAt(it)) }
    }
    visit(root)
    return out
}
