package com.carai.app.android.host

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 系统把读文件的授权绑在代理页上，代理页一关就收回：读完之前不能关 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class HostResultsTest {
    private val host = Robolectric.buildActivity(Activity::class.java).setup().get()

    /** 打开代理页，再由系统返回一个文件 */
    private fun picked(): ResultProxyActivity {
        val proxy = Robolectric.buildActivity(ResultProxyActivity::class.java, shadowOf(host).nextStartedActivity).setup().get()
        shadowOf(proxy).receiveResult(shadowOf(proxy).nextStartedActivityForResult.intent, Activity.RESULT_OK, Intent().setData(Uri.parse("content://media/1")))
        return proxy
    }

    @Test
    fun staysOpenUntilTheFileHasBeenRead() {
        var done: (() -> Unit)? = null
        HostResults.launchForFiles(host, Intent("pick")) { _, _, release -> done = release }
        val proxy = picked()
        assertFalse(proxy.isFinishing)
        done!!()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(proxy.isFinishing)
    }

    @Test
    fun closesAtOnceWhenNoFileIsNeeded() {
        val codes = ArrayList<Int>()
        HostResults.launch(host, Intent("pick")) { code, _ -> codes += code }
        assertTrue(picked().isFinishing)
        assertEquals(listOf(Activity.RESULT_OK), codes)
    }
}
