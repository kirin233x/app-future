package com.carai.app.android.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.RemoteViews
import com.carai.app.android.DeepLinkActivity
import com.carai.app.android.R
import com.carai.app.host.AppHost
import org.json.JSONObject

/** 桌面小组件的内容和绘制。内容由共享层拼好（core.widget.HomeWidgetContent），这里只管显示 */
object HomeWidgets {
    /** 小组件 id → 对应的 Provider。新的小组件在这里登记 */
    private val providers = mapOf("vehicle" to VehicleWidgetProvider::class.java)

    /** 保存内容并立即刷新。没添加小组件时只保存 */
    fun update(context: Context, id: String, content: JSONObject) {
        val provider = providers[id] ?: return
        prefs(context).edit().putString(id, content.toString()).apply()
        AppWidgetManager.getInstance(context)?.updateAppWidget(ComponentName(context, provider), render(context, id))
    }

    /** 用上次保存的内容绘制；一次都没保存过时显示布局里的默认提示 */
    fun render(context: Context, id: String): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_status)
        val saved = prefs(context).getString(id, null)?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (saved != null) bind(views, saved)
        val link = saved?.optString("link").orEmpty()
        val open = if (link.isNotEmpty()) Intent(Intent.ACTION_VIEW, Uri.parse(link), context, DeepLinkActivity::class.java)
        else context.packageManager.getLaunchIntentForPackage(context.packageName)
        if (open != null) {
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            views.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context, "widget_$id".hashCode(), open, flags))
        }
        return views
    }

    private fun bind(views: RemoteViews, c: JSONObject) {
        val hint = c.optString("hint")
        views.setViewVisibility(R.id.widget_hint, if (hint.isEmpty()) View.GONE else View.VISIBLE)
        views.setViewVisibility(R.id.widget_body, if (hint.isEmpty()) View.VISIBLE else View.GONE)
        views.setTextViewText(R.id.widget_hint, hint)
        views.setTextViewText(R.id.widget_title, c.optString("title"))
        views.setTextViewText(R.id.widget_value, c.optString("value"))
        views.setTextViewText(R.id.widget_unit, c.optString("unit"))
        views.setTextViewText(R.id.widget_status, c.optString("status"))
        views.setTextViewText(R.id.widget_footer, c.optString("footer"))
        val progress = c.optInt("progress", -1)
        views.setViewVisibility(R.id.widget_progress_row, if (progress >= 0) View.VISIBLE else View.GONE)
        views.setProgressBar(R.id.widget_progress, 100, progress.coerceIn(0, 100), false)
        views.setTextViewText(R.id.widget_progress_text, c.optString("progressText"))
    }

    private fun prefs(context: Context) = context.getSharedPreferences("home_widgets", Context.MODE_PRIVATE)
}

/** 车况小组件。系统每 30 分钟（系统允许的最短间隔）叫醒一次，没有 App 进程时会先拉起一个 */
class VehicleWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // 先用旧内容画上，再去拉新的
        manager.updateAppWidget(ids, HomeWidgets.render(context, "vehicle"))
        // 告诉共享层是小组件拉起的：推送、长连接、网页内核都不会初始化
        AppHost.launch("widget")
        val pending = goAsync()
        var finished = false
        val finish = { if (!finished) { finished = true; pending.finish() } }
        // 广播超过 10 秒系统会判定无响应
        Handler(Looper.getMainLooper()).postDelayed(finish, 8_000)
        AppHost.call("widget.refresh", "{}") { finish() }
    }
}
