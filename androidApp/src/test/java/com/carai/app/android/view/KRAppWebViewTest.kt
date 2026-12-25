package com.carai.app.android.view

import android.app.Activity
import android.app.Application
import android.os.Looper
import android.view.WindowInsets
import android.view.WindowInsetsAnimation
import android.widget.FrameLayout
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 键盘弹起时，网页只让出真正被挡住的部分 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class KRAppWebViewTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()

    /** 从窗口最外层派发，确认能穿过系统布局到达网页 */
    private fun keyboard(web: KRAppWebView, height: Int) {
        val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height)).build()
        web.windowInsets = { insets }
        web.rootView.dispatchWindowInsetsAnimationEnd(WindowInsetsAnimation(WindowInsets.Type.ime(), null, 0))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun leavesRoomForTheKeyboard() {
        val web = KRAppWebView(activity)
        val bottomBar = 40
        val fill = FrameLayout.LayoutParams.MATCH_PARENT
        activity.setContentView(FrameLayout(activity).apply { addView(web, FrameLayout.LayoutParams(fill, fill).apply { bottomMargin = bottomBar }) })
        shadowOf(Looper.getMainLooper()).idle()
        val top = IntArray(2).also(web::getLocationInWindow)[1]
        assertEquals("网页应该到工具栏为止", bottomBar, web.rootView.height - top - web.height)
        keyboard(web, 300)
        assertEquals(300 - bottomBar, web.paddingBottom)
        keyboard(web, 20) // 比下面的工具栏还矮，没挡住
        assertEquals(0, web.paddingBottom)
        keyboard(web, 300)
        keyboard(web, 0)
        assertEquals(0, web.paddingBottom)
    }
}
