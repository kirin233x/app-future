package com.carai.app.android

import android.app.Activity
import android.os.Bundle
import com.carai.app.android.host.OffStackActivity
import com.carai.app.android.host.PageStack

/**
 * 外部链接入口（`carai://`、App Links），透明、立即关闭，把链接交给共享层路由。
 * 单独一个 Activity：从浏览器拉起时会落在浏览器的任务栈里，页面必须开在自己的任务栈。
 */
class DeepLinkActivity : Activity(), OffStackActivity {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent?.dataString
        if (url != null && savedInstanceState == null) PageStack.openLink(this, url, "link")
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
