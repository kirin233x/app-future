package com.carai.app.android.view

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import android.webkit.ValueCallback
import android.webkit.WebChromeClient.FileChooserParams
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import java.util.concurrent.atomic.AtomicInteger

/**
 * 网页的 `<input type="file">`。
 *
 * 不用 `HostResults`：它的透明代理页一关闭，系统就收回读文件的授权，而网页往往稍后提交表单时才读文件。
 * 由网页所在的 Activity 自己接收结果，授权在页面关闭前一直有效。
 */
internal object WebFileChooser {
    private val nextId = AtomicInteger()

    /** 返回 false 表示打不开。返回 true 后 [callback] 一定会被调用一次，否则网页里的按钮会一直失效 */
    fun open(context: Context, params: FileChooserParams, callback: ValueCallback<Array<Uri>>): Boolean {
        val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<ComponentActivity>().firstOrNull() ?: return false
        var launcher: ActivityResultLauncher<Intent>? = null
        launcher = activity.activityResultRegistry.register("carai.web.file.${nextId.incrementAndGet()}", ActivityResultContracts.StartActivityForResult()) { result ->
            launcher?.unregister()
            callback.onReceiveValue(if (result.resultCode == Activity.RESULT_OK) picked(context, result.data) else null)
        }
        return try {
            launcher.launch(intent(params))
            true
        } catch (e: ActivityNotFoundException) {
            launcher.unregister()
            false
        }
    }

    private fun intent(params: FileChooserParams): Intent {
        // accept 可以写 MIME，也可以写扩展名（.pdf），一项里还可能用逗号隔开多个
        val types = params.acceptTypes.flatMap { it.split(',') }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            .map { if (it.startsWith('.')) MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.drop(1)) else it }
        // 有不认识的扩展名时不过滤，否则用户选不到需要的文件
        val known = if (types.any { it == null }) emptyList() else types.filterNotNull().distinct()
        return Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = known.singleOrNull() ?: "*/*"
            if (known.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, known.toTypedArray())
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
        }
    }

    private fun picked(context: Context, data: Intent?): Array<Uri>? {
        val clip = data?.clipData
        val uris = if (clip != null) (0 until clip.itemCount).map { clip.getItemAt(it).uri } else listOf(data?.data)
        // 选择器可能是任意 App：不收 file:// 和本 App 自己的内容，防止它让网页把 App 的私有文件传走
        return uris.filterNotNull().filter { it.scheme == "content" && it.authority?.startsWith(context.packageName) == false }.toTypedArray().takeIf { it.isNotEmpty() }
    }
}
