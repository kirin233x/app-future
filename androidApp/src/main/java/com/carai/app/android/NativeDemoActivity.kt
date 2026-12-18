package com.carai.app.android

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject

/** 原生页面示例：演示 Kuikly → 原生页面跳转与传参（页面名 `native/demo`） */
class NativeDemoActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val name = intent.getStringExtra("name").orEmpty()
        val params = intent.getStringExtra("params").orEmpty()
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(TextView(context).apply { text = "这是 Android 原生页面\nnative/$name\n参数：$params"; gravity = Gravity.CENTER; textSize = 16f })
            addView(TextView(context).apply {
                text = "返回"
                textSize = 16f
                setPadding(40, 40, 40, 40)
                setOnClickListener { finish() }
            })
        })
    }

    companion object {
        fun start(context: Context, name: String, params: JSONObject) {
            context.startActivity(Intent(context, NativeDemoActivity::class.java).putExtra("name", name).putExtra("params", params.toString()))
        }
    }
}
