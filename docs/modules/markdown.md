# Markdown

**职责**：把 Markdown 文字显示成界面，助手的回答、说明、公告、更新内容都用它。**不认识业务，也没有办法触发任何操作**。

**位置**：解析 `core.markdown`（纯 Kotlin，JVM 单测）· 显示 `uikit.components.MarkdownText`。没有引入第三方库：现成的 Kotlin 多平台 Markdown 库都没有鸿蒙版本。

## 用法

```kotlin
MarkdownText("本周开了 **128 公里**，[查看报告](carai://driving_report)")
MarkdownText(answer, streaming = true)                       // 还在生成
MarkdownText(notice, imageHosts = listOf("cdn.example.com")) // 允许显示这些域名的图片
Markdown.plainText(answer)                                   // 去掉标记，给分享、读屏、摘要用

把用户、商家、服务端写的内容拼进 Markdown 之前先过 `Markdown.escape(text)`，里面的链接和标记就不会生效。
```

工具箱 → 组件目录 → Markdown 有全部语法和流式的演示。

## 支持的语法

标题（六级，显示成三种大小）、段落（回车就换行）、加粗、斜体、删除线、嵌套列表、任务列表、引用、行内代码、围栏代码（横向滚动、整段复制）、分割线、表格（对齐；放不下时横向滚动）、链接、裸网址、图片、转义、常用实体。长按选字，可以复制、全选。

**不支持**：公式、流程图、代码高亮、脚注、引用式链接 `[a][1]`、缩进代码块、原始 HTML（显示原文；表格里的 `<br>` 当换行）。需要时再加。

## 安全

内容一律当作不可信：

- 链接只留 `https http carai tel mailto`，其余（`javascript:`、`file:`、`intent:`…）只显示文字；点击走 `rememberLinkOpener(source = LinkSource.H5)`，只能打开对外开放的页面，网页按域名规则处理。
- 图片只加载 `imageHosts` 里的域名，而且必须是 https；默认一张都不加载，显示成链接。远程图片会暴露用户的 IP 和阅读时间，不能让内容自己决定加载什么。
- 全文最多 10 万字，嵌套 8 层，表格 12 列 200 行，超出的截掉。任何输入都不抛异常。

## 边生成边显示

`MarkdownStream.update(到目前为止的全文)` 返回现在能显示的内容，`finish()` 返回最终结果。

- 空行之后开始了新的一段，前面的就稳定了，不再重新解析，界面上对应的部分也不重画；只有最后一段会随文字变化。
- 不管文字怎么分段到达，`finish()` 都和一次性 `Markdown.parse` 完全一样（单测用随机分段验证）。
- 末尾没写完的强调、代码、链接先按写完了显示，不会闪一下 `**`。
- 写完时只是打开长按选字，已经显示的段落不重建。
- 一段特别长、中间没有空行时（几百行的列表或代码），这一段每次都会重新解析。

## 测试

`MarkdownTest`（语法、随机分段、恶意输入、解析次数）、`MarkdownPageTest`（真实页面里长按、复制、表格横滑、流式）。iOS、鸿蒙上的选字和横滑要真机确认。
