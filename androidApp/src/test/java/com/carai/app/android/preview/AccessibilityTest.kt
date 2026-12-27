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
            "settings" to "{}", "login" to "{}", "feedback" to "{}", "message_center" to "{}", "garage" to "{}", "orders" to "{}", "post_editor" to "{}", "booking" to """{"type":"test_drive"}""", "charging_stations" to "{}",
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
            val cancel = screenPosition(root, "取消")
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

    /** 名称是 [label] 的元素中心（dp） */
    private fun screenPosition(root: View, label: String): Pair<Float, Float> {
        fun find(v: View): View? = if (v.contentDescription == label) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        val v = checkNotNull(find(root)) { "找不到 $label" }
        val at = IntArray(2).also(v::getLocationInWindow)
        val d = root.resources.displayMetrics.density
        return (at[0] + v.width / 2) / d to (at[1] + v.height / 2) / d
    }

    private companion object {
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
        if (onScreen && v.importantForAccessibility != View.IMPORTANT_FOR_ACCESSIBILITY_NO) {
            val info = AccessibilityNodeInfo.obtain().also(v::onInitializeAccessibilityNodeInfo)
            val label = (info.contentDescription ?: info.text)?.toString().orEmpty()
            if (label.isNotEmpty() || info.isClickable) {
                out += ScreenReaderNode(label, info.className?.toString().orEmpty().substringAfterLast('.'), info.isClickable, (v.width / density).toInt(), (v.height / density).toInt())
            }
        }
        if (v is ViewGroup) (0 until v.childCount).forEach { visit(v.getChildAt(it)) }
    }
    visit(root)
    return out
}
