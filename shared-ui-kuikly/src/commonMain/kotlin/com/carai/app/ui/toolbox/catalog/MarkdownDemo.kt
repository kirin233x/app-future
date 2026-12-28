package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.MarkdownText
import kotlinx.coroutines.delay

@Composable
internal fun MarkdownDemo() {
    val overlay = LocalOverlay.current
    DemoSection("全部语法（长按选字）") { MarkdownText(SAMPLE, imageHosts = listOf("example.com"), onLink = { overlay.toast(it) }) }
    DemoSection("边生成边显示") {
        var round by remember { mutableIntStateOf(0) }
        var shown by remember { mutableIntStateOf(0) }
        var done by remember { mutableStateOf(false) }
        LaunchedEffect(round) {
            if (round == 0) return@LaunchedEffect
            done = false
            shown = 0
            while (shown < ANSWER.length) { delay(40); shown += 4 }
            done = true
        }
        AppButton("开始", size = ButtonSize.Medium) { round++ }
        MarkdownText(ANSWER.take(shown), streaming = !done)
    }
}

private val ANSWER = "## 本周行程\n一共开了 **128.5 公里**，比上周少一些。\n\n- 周五最长：`61.8 km`\n- 周四没有开车\n\n| 日期 | 里程 |\n|---|--:|\n| 周一 | 32.5 km |\n| 周五 | 61.8 km |\n"

private val SAMPLE = """
# 一级标题
## 二级标题
正文里有 **加粗**、*斜体*、~~删除~~、`行内代码` 和 [链接](https://example.com)，
换行会保留。

- 第一项
  - 嵌套的一项
  - 内容比较长的一项，看换行以后是不是和上面的文字对齐，而不是和圆点对齐
- [x] 已经完成
- [ ] 还没完成

1. 先看车门
2. 再查记录

> 引用一段话，里面也可以有 **加粗**。

```kotlin
val report = reports.week(vin).getOrNull() ?: return   // 很长的一行可以横向滚动
```

| 项目 | 本周 | 上周 | 说明 |
|:--|--:|--:|:-:|
| 里程 | 128.5 km | 140.0 km | 少了一些 |
| 百公里电耗 | 14.2 度 | 15.1 度 | 天气变暖，空调开得少 |

---
![没有放行的图片显示成链接](https://other.test/a.png)

<b>HTML 只显示原文</b>
""".trimIndent()
