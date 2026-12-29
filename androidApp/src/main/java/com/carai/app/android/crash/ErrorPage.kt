package com.carai.app.android.crash

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.carai.app.core.i18n.AppLanguage
import com.carai.app.core.i18n.AppLocale
import com.carai.app.ui.runtime.AppRuntime

/**
 * 页面崩溃后盖在容器上的原生页（Kuikly 已经不可用，只能用原生 View）。
 * 正式包：说明 + 重试 + 返回；调试包（[stack] 不为空）多显示可滚动、可复制的堆栈，并能关掉继续看原页面。
 */
internal class ErrorPage(private val activity: Activity, stack: String?, onRetry: () -> Unit, onDismiss: () -> Unit) : FrameLayout(activity) {
    private val dp = resources.displayMetrics.density
    // 共享层没启动成功时也要能显示，所以不能依赖 AppRuntime
    private val dark = runCatching { AppRuntime.graph.core.theme.isDark.value }.getOrDefault(false)
    private val zh = AppLocale.current != AppLanguage.EN
    private val textPrimary = if (dark) 0xFFF2F2F4.toInt() else 0xFF18181A.toInt()
    private val textSecondary = if (dark) 0xFF9B9BA0.toInt() else 0xFF6B6B70.toInt()
    private val subtle = if (dark) 0xFF252527.toInt() else 0xFFEFEFF1.toInt()
    private val brand = if (dark) 0xFFF2F2F4.toInt() else 0xFF18181A.toInt()

    init {
        setBackgroundColor(if (dark) 0xFF0E0E0F.toInt() else 0xFFFFFFFF.toInt())
        isClickable = true // 挡住下面坏掉的页面
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(px(24), px(if (stack == null) 0 else 64), px(24), px(32))
        }
        column.addView(text(tr("页面出错了", "This page stopped working"), 18f, textPrimary, bold = true))
        column.addView(
            text(tr("问题已记录。你可以重试，或返回上一页。", "We've logged the problem. Try again, or go back."), 14f, textSecondary),
            lp(top = 8),
        )
        if (stack != null) {
            val trace = text(stack.replace("\tat ", "· "), 11f, textPrimary).apply { typeface = Typeface.MONOSPACE; gravity = Gravity.START; setTextIsSelectable(true); setPadding(px(12), px(12), px(12), px(12)) }
            column.addView(
                ScrollView(activity).apply { background = round(subtle, 12); addView(trace) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = px(16) },
            )
        }
        column.addView(button(tr("重试", "Try again"), brand, if (dark) 0xFF18181A.toInt() else 0xFFFFFFFF.toInt(), onRetry), row(top = 24))
        if (stack != null) {
            column.addView(button(tr("复制堆栈", "Copy stack trace"), subtle, textPrimary) { copy(stack) }, row(top = 12))
            column.addView(button(tr("关闭", "Dismiss"), subtle, textPrimary, onDismiss), row(top = 12))
        }
        // 根页面没有上一页，返回等于退出 App，不提供
        if (!activity.isTaskRoot) column.addView(button(tr("返回", "Go back"), subtle, textPrimary) { activity.finish() }, row(top = 12))
        val height = if (stack == null) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT
        addView(column, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height, Gravity.CENTER))
    }

    private fun tr(zhText: String, enText: String) = if (zh) zhText else enText
    private fun px(value: Int) = (value * dp).toInt()
    private fun round(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = radius * dp }
    private fun lp(top: Int) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(top) }
    private fun row(top: Int) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(46)).apply { topMargin = px(top) }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(activity).apply {
        text = value
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun button(label: String, bg: Int, fg: Int, onClick: () -> Unit): View = text(label, 16f, fg).apply {
        background = round(bg, 12)
        setOnClickListener { onClick() }
    }

    private fun copy(value: String) {
        (activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.setPrimaryClip(ClipData.newPlainText("crash", value))
    }
}
