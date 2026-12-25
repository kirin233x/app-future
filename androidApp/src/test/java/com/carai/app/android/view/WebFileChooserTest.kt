package com.carai.app.android.view

import android.app.Activity
import android.app.Application
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import android.webkit.WebChromeClient.FileChooserParams
import androidx.activity.ComponentActivity
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 网页 `<input type="file">`：过滤类型、结果只回一次、不收本 App 的私有文件 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class WebFileChooserTest {
    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    private val answers = ArrayList<Array<Uri>?>()

    @Before
    fun setUp() {
        shadowOf(MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("pdf", "application/pdf")
    }

    private fun open(vararg accept: String, mode: Int = FileChooserParams.MODE_OPEN, context: Context = activity) =
        WebFileChooser.open(context, Params(accept, mode)) { answers += it }

    /** 打开选择器，再由系统返回 [data] */
    private fun pick(code: Int, data: Intent?): Intent {
        val started = shadowOf(activity).nextStartedActivityForResult
        shadowOf(activity).receiveResult(started.intent, code, data)
        return started.intent
    }

    @Test
    fun filtersByMimeTypeAndExtension() {
        assertTrue(open("image/*"))
        assertEquals("image/*", pick(Activity.RESULT_CANCELED, null).type)
        assertTrue(open(".pdf,image/png", mode = FileChooserParams.MODE_OPEN_MULTIPLE))
        val both = pick(Activity.RESULT_CANCELED, null)
        assertEquals("*/*", both.type)
        assertArrayEquals(arrayOf("application/pdf", "image/png"), both.getStringArrayExtra(Intent.EXTRA_MIME_TYPES))
        assertTrue(both.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
        assertTrue(open(".unknown", "image/png"))
        val unknown = pick(Activity.RESULT_CANCELED, null)
        assertEquals("*/*", unknown.type)
        assertNull(unknown.getStringArrayExtra(Intent.EXTRA_MIME_TYPES))
    }

    @Test
    fun answersOnceAndCanBeOpenedAgain() {
        val a = Uri.parse("content://media/1")
        val b = Uri.parse("content://media/2")
        open()
        pick(Activity.RESULT_CANCELED, null)
        open()
        pick(Activity.RESULT_OK, Intent().setData(a))
        open(mode = FileChooserParams.MODE_OPEN_MULTIPLE)
        pick(Activity.RESULT_OK, Intent().apply { clipData = ClipData.newRawUri("", a).apply { addItem(ClipData.Item(b)) } })
        assertEquals(listOf(null, listOf(a), listOf(a, b)), answers.map { it?.toList() })
    }

    @Test
    fun rejectsPrivateFiles() {
        open()
        pick(Activity.RESULT_OK, Intent().setData(Uri.parse("file:///data/data/${activity.packageName}/files/token")))
        open()
        pick(Activity.RESULT_OK, Intent().setData(Uri.parse("content://${activity.packageName}.fileprovider/x")))
        assertEquals(listOf(null, null), answers)
    }

    @Test
    fun failsWithoutActivity() {
        assertFalse(open(context = RuntimeEnvironment.getApplication()))
        assertTrue(answers.isEmpty())
    }

    private class Params(private val accept: Array<out String>, private val mode: Int) : FileChooserParams() {
        override fun getMode() = mode
        override fun getAcceptTypes() = accept.map { it }.toTypedArray()
        override fun isCaptureEnabled() = false
        override fun getTitle() = null
        override fun getFilenameHint() = null
        override fun createIntent() = Intent()
    }
}
