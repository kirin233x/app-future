package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.media.MediaLimits
import com.carai.app.core.media.PickedMedia
import com.carai.app.core.web.WebScopes
import com.carai.app.core.web.WebSite
import com.carai.app.domain.App
import com.carai.app.domain.web.WebScenes
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.pickMedia
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.ChipGroup
import com.carai.app.uikit.components.ImageGrid
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.localImageUrl
import com.carai.app.uikit.components.media.AppVideo
import com.carai.app.uikit.components.media.AppWebView
import com.carai.app.uikit.components.media.FrameAnimation
import com.carai.app.uikit.components.media.MediaTile
import com.carai.app.uikit.components.media.VideoFit
import com.carai.app.uikit.components.media.VideoStatus
import com.carai.app.uikit.components.media.WebContainer
import com.carai.app.uikit.components.media.rememberVideoState
import com.carai.app.uikit.components.media.rememberWebContainerState
import com.carai.app.uikit.components.media.rememberWebViewState
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.rememberSafeScope
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.geometry.CornerRadius
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.layout.ContentScale
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** 媒体与图形；图表、二维码等图形类演示在 GraphicsDemos.kt */
internal val mediaDemos = DemoGroup("媒体与图形", listOf(
    ComponentDemo("image", "图片", "AppImage", AppIcons.IMAGE, "网络 / 本地图片，自带加载占位、失败占位、淡入与重试；GIF 自动播放。",
        code = "AppImage(url, Modifier.size(80.dp), shape = CircleShape)\nAppImage(url, Modifier.fillMaxWidth().aspectRatio(2f), retryable = true)\nAppImage(url, Modifier.size(80.dp), fallback = { DefaultPicture() })\nAppImage(url, Modifier.size(200.dp, 80.dp), reveal = 0.5f) // 只显示左边一半，边缘渐隐") { ImageDemo() },
    ComponentDemo("image_preview", "大图预览", "ImagePreview", AppIcons.FULLSCREEN, "左右滑动、双指缩放、双击放大、单击关闭。",
        code = "val overlay = LocalOverlay.current\nImageGrid(urls) { index -> overlay.previewImages(urls, index) }") { ImagePreviewDemo() },
    ComponentDemo("media_tile", "选照片", "MediaTile", AppIcons.CHECK, "选照片页的一格：序号、视频时长、选满后变暗；多格用 PagingGrid 按顺序排。业务页面用 pickMedia 打开整个选择页，数量在 MediaLimits 里限制。",
        code = "val picked = pickMedia(graph, overlay, MediaLimits(maxImages = 9, maxVideos = 1, maxTotal = 9, maxVideoSeconds = 60))\nPagingGrid(paginator, columns = 3, key = { it.id }, spacing = 2.dp) { photo ->\n    MediaTile(photo.uri, order = selected.indexOf(photo) + 1, onToggle = { toggle(photo) }) { preview(photo) }\n}") { MediaTileDemo() },
    ComponentDemo("frame_animation", "帧动画", "FrameAnimation", AppIcons.LAYERS, "按固定帧率切换内容或图片，适合充电、扫描这类少量帧的动效。",
        code = "FrameAnimation(frameCount = 4, fps = 4) { frame -> BatteryFrame(frame) }\nFrameAnimation(frames = urls, Modifier.size(120.dp), fps = 8)") { FrameAnimationDemo() },
    ComponentDemo("video", "视频", "AppVideo", AppIcons.VIDEO, "封面、进度拖动、静音、全屏、失败重试；滑出屏幕自动暂停。",
        code = "AppVideo(url, Modifier.fillMaxWidth().aspectRatio(16f / 9f),\n    cover = coverUrl,\n    onFullscreen = { Router.push(Pages.VIDEO, mapOf(\"url\" to url)) })") { VideoDemo() },
    ComponentDemo("scene3d", "3D 模型", "Scene3D", AppIcons.CAR, "单指转动、双指缩放；可换贴图、开合部件、换天空盒、在模型上放标签。必须处理 error，设备不支持时换成平面图。",
        code = "val scene = rememberScene3DState()\nScene3D(\"scene3d/demo_car\", SceneStyle(\"scene3d/env/studio\"), Modifier.fillMaxSize(), scene,\n    rotations = rotations, texture = texture, anchors = anchors) { node -> select(node) }\nif (scene.error != null) CarSideArt()") { Scene3DDemo() },
    ComponentDemo("web_view", "内嵌网页", "AppWebView", AppIcons.GLOBE, "默认只打开 https；App 与网页双向通信；carai:// 链接走路由。",
        code = "val web = rememberWebViewState()\nAppWebView(url, Modifier.fillMaxSize(), web,\n    onMessage = { json -> handle(json) })\nweb.evaluate(\"document.title\") { title = it }\n// 网页里：window.CarAI.postMessage(JSON.stringify({type: 'close'}))") { WebViewDemo() },
    ComponentDemo("web_container", "网页容器", "WebContainer", AppIcons.CODE, "按域名和入口开放 JS 方法，权限统一登记，打开网页时不用传回调。",
        code = "Router.openWeb(url, scene = WebScenes.ACTIVITY.id)\n// 网页里：\nconst user = await carai.call('account.profile')\ncarai.on('theme', e => setDark(e.dark))\n// App 里登记方法：\nclass OrderWebModule(..) : WebModule {\n    override val methods = listOf(WebMethod(\"order.pay\", WebScopes.APP, \"支付\") { c -> .. })\n}") { WebContainerDemo() },
) + graphicsDemos + shareDemos + promotionDemos)

internal val demoImages = (1..9).map { "https://picsum.photos/seed/carai$it/600/400" }

@Composable
internal fun Caption(text: String) = Text(text, style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textSecondary))

@Composable
private fun MediaTileDemo() {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    var selected by remember { mutableStateOf(listOf(0)) }
    var picked by remember { mutableStateOf<List<PickedMedia>>(emptyList()) }
    DemoSection("一格（最多选 2 个）") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
            repeat(4) { i ->
                MediaTile(
                    demoImages[i], selected.indexOf(i) + 1, Modifier.weight(1f), videoMs = if (i == 1) 65_000 else null, enabled = i in selected || selected.size < 2,
                    onToggle = { if (i in selected) selected = selected - i else if (selected.size < 2) selected = selected + i else overlay.toast("选满了") },
                ) { overlay.previewImages(demoImages, i) }
            }
        }
    }
    DemoSection("整个选择页") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
            AppButton("9 张照片", Modifier.weight(1f), variant = ButtonVariant.Secondary) { scope.launch { picked = pickMedia(App.graph, overlay, MediaLimits(maxImages = 9)) } }
            AppButton("照片 + 1 个视频", Modifier.weight(1f), variant = ButtonVariant.Secondary) { scope.launch { picked = pickMedia(App.graph, overlay, MediaLimits(maxImages = 9, maxVideos = 1, maxTotal = 9, maxVideoSeconds = 60)) } }
        }
        val shown = picked.map { localImageUrl(it.preview) }
        ImageGrid(shown) { overlay.previewImages(shown, it) }
    }
}

@Composable
private fun ImageDemo() {
    DemoSection("形状") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            Labeled("直角") { AppImage(demoImages[0], Modifier.size(72.dp)) }
            Labeled("圆角") { AppImage(demoImages[1], Modifier.size(72.dp), shape = RoundedCornerShape(AppDimens.radiusBlock)) }
            Labeled("圆形") { AppImage(demoImages[2], Modifier.size(72.dp), shape = CircleShape) }
        }
    }
    DemoSection("缩放模式") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            listOf("Crop" to ContentScale.Crop, "Fit" to ContentScale.Fit, "FillBounds" to ContentScale.FillBounds).forEach { (name, scale) ->
                Labeled(name) { AppImage(demoImages[3], Modifier.size(72.dp), scale, RoundedCornerShape(AppDimens.radiusSmall)) }
            }
        }
    }
    DemoSection("加载中 / 失败 / 无地址") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            val shape = RoundedCornerShape(AppDimens.radiusSmall)
            Labeled("加载中") { AppImage("https://example.com/loading.jpg", Modifier.size(72.dp), shape = shape) }
            Labeled("失败") { AppImage("https://example.com/fail.jpg", Modifier.size(72.dp), shape = shape) }
            Labeled("无地址") { AppImage(null, Modifier.size(72.dp), shape = shape) }
        }
    }
    DemoSection("失败后点击重试") {
        AppImage("https://example.com/fail-retry.jpg", Modifier.fillMaxWidth().height(140.dp), shape = RoundedCornerShape(AppDimens.radiusBlock), retryable = true)
    }
    DemoSection("失败时用默认内容；换图后不留上一张") {
        var picked by remember { mutableStateOf(0) }
        val urls = listOf(demoImages[4], "https://example.com/fail-broken.jpg", "")
        ChipGroup(listOf("正常", "损坏", "没有图"), setOf(picked), { it.firstOrNull()?.let { i -> picked = i } })
        AppImage(urls[picked], Modifier.fillMaxWidth().height(140.dp), shape = RoundedCornerShape(AppDimens.radiusBlock), fallback = { BodyText("默认内容") })
    }
    DemoSection("九宫格（自动决定列数，超出显示 +N）") {
        val overlay = LocalOverlay.current
        ImageGrid(demoImages) { overlay.previewImages(demoImages, it) }
    }
}

@Composable
private fun Labeled(name: String, content: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) { content(); Caption(name) }
}

@Composable
private fun ImagePreviewDemo() {
    val overlay = LocalOverlay.current
    DemoSection("点击任意一张") {
        ImageGrid(demoImages.take(6)) { overlay.previewImages(demoImages.take(6), it) }
    }
    DemoSection("单张") {
        AppImage(demoImages[7], Modifier.fillMaxWidth().height(160.dp).clickable { overlay.previewImages(listOf(demoImages[7]), 0) }, shape = RoundedCornerShape(AppDimens.radiusBlock))
    }
}

@Composable
private fun FrameAnimationDemo() {
    var playing by remember { mutableStateOf(true) }
    DemoSection("充电中（自绘 5 帧）") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space5)) {
            FrameAnimation(frameCount = 5, Modifier.size(96.dp, 44.dp), fps = 3, playing = playing) { ChargeFrame(it) }
            AppButton(if (playing) "暂停" else "播放", Modifier.width(96.dp), variant = ButtonVariant.Secondary) { playing = !playing }
        }
    }
    DemoSection("只播放一次") {
        var round by remember { mutableStateOf(0) }
        var done by remember { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space5)) {
            key(round) { FrameAnimation(frameCount = 5, Modifier.size(96.dp, 44.dp), fps = 4, loop = false, onFinish = { done = true }) { ChargeFrame(it) } }
            AppButton("重播", Modifier.width(96.dp), variant = ButtonVariant.Secondary) { done = false; round++ }
            Caption(if (done) "已播完" else "播放中")
        }
    }
    DemoSection("图片帧") {
        FrameAnimation(demoImages.take(4), Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(AppDimens.radiusBlock)), fps = 2, contentScale = ContentScale.Crop)
    }
}

/** 电池外框 + 逐格点亮 */
@Composable
private fun ChargeFrame(frame: Int) {
    val line = AppColors.textSecondary
    val fill = AppColors.success
    Canvas(Modifier.fillMaxSize()) {
        val w = 2.dp.toPx()
        val body = Size(size.width - 8.dp.toPx(), size.height)
        drawRoundRect(line, Offset(w / 2, w / 2), Size(body.width - w, body.height - w), CornerRadius(10.dp.toPx(), 10.dp.toPx()), Stroke(w))
        drawRoundRect(line, Offset(body.width + 2.dp.toPx(), size.height * 0.32f), Size(4.dp.toPx(), size.height * 0.36f), CornerRadius(w, w))
        val pad = 6.dp.toPx()
        val gap = 3.dp.toPx()
        val cell = (body.width - pad * 2 - gap * 3) / 4
        repeat(frame) { i -> drawRoundRect(fill, Offset(pad + i * (cell + gap), pad), Size(cell, body.height - pad * 2), CornerRadius(5.dp.toPx(), 5.dp.toPx())) }
    }
}

private const val SAMPLE_VIDEO = "https://www.w3schools.com/html/mov_bbb.mp4"

@Composable
private fun Scene3DDemo() {
    AppButton("打开 3D 车模", Modifier.fillMaxWidth()) { Router.push(Pages.DEMO_CAR_MODEL) }
}

@Composable
private fun VideoDemo() {
    val video = rememberVideoState()
    val frame = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(AppDimens.radiusBlock))
    DemoSection("基础用法") {
        AppVideo(SAMPLE_VIDEO, frame, video, cover = demoImages[4], onFullscreen = {
            video.pause()
            Router.push(Pages.VIDEO, mapOf("url" to SAMPLE_VIDEO, "title" to "示例视频", "cover" to demoImages[4], "start" to video.positionMs))
        })
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            AppButton(if (video.status == VideoStatus.PLAYING) "暂停" else "播放", Modifier.weight(1f), variant = ButtonVariant.Secondary) { video.toggle() }
            AppButton("跳到 5 秒", Modifier.weight(1f), variant = ButtonVariant.Secondary) { video.seekTo(5000) }
        }
        Caption("状态 ${video.status}，${video.positionMs / 1000} / ${video.durationMs / 1000} 秒")
    }
    DemoSection("静音循环的背景短片（无控制条）") {
        AppVideo(SAMPLE_VIDEO, frame, rememberVideoState(autoPlay = true, muted = true), cover = demoImages[5], fit = VideoFit.COVER, controls = false, loop = true)
    }
    DemoSection("加载失败") { AppVideo("https://example.invalid/none.mp4", frame, rememberVideoState(autoPlay = true)) }
}

private val sampleHtml = """
<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>示例网页</title>
<style>body{font:15px/1.6 sans-serif;margin:16px;color:#222;background:#fff}button,a{display:block;width:100%;margin:8px 0;padding:10px;border:0;border-radius:10px;background:#eaf0ff;color:#2f6bff;text-align:center;font-size:15px;box-sizing:border-box;text-decoration:none}</style></head>
<body><div id="log">等待 App 的消息…</div>
<button onclick="window.CarAI.postMessage(JSON.stringify({type:'hello',time:Date.now()}))">网页 → App 发消息</button>
<a href="carai://settings">carai:// 打开设置页</a><a href="tel:400000000">拨号（外部链接）</a>
<script>window.addEventListener('carai',function(e){document.getElementById('log').textContent='收到 App：'+e.detail.text})</script></body></html>
"""

@Composable
private fun WebViewDemo() {
    val overlay = LocalOverlay.current
    val web = rememberWebViewState()
    var count by remember { mutableStateOf(0) }
    DemoSection("双向通信") {
        AppWebView("", Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(AppDimens.radiusBlock)), web, html = sampleHtml,
            onMessage = { overlay.toast("收到网页：$it") }, onExternal = { overlay.toast("外部链接：$it") })
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            AppButton("App → 网页", Modifier.weight(1f), variant = ButtonVariant.Secondary) { count++; web.postMessage("{\"text\":\"第 $count 条\"}") }
            AppButton("读取标题", Modifier.weight(1f), variant = ButtonVariant.Secondary) { web.evaluate("document.title") { overlay.toast(it.ifEmpty { "无返回" }) } }
        }
    }
}

/** 用全部权限打开自带的 HTML，逐个试 graph.web 里登记的方法 */
@Composable
private fun WebContainerDemo() {
    val web = App.graph.web
    val html = remember { methodHtml(web.allMethods.map { it.name to it.description }, web.allTopics.map { it.name }) }
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope("web_demo")
    val state = rememberWebContainerState()
    DemoSection("JS 方法（自带 HTML，全部权限）") {
        WebContainer(web, "", Modifier.fillMaxWidth().height(360.dp).clip(RoundedCornerShape(AppDimens.radiusBlock)), state, html = html, htmlSite = WebSite("调试", scopes = WebScopes.ALL))
    }
    DemoSection("离开前确认（先点 page.confirmLeave，没点过直接离开）") {
        AppButton("模拟返回", variant = ButtonVariant.Secondary) { scope.launch { overlay.toast(if (state.confirmLeave(overlay)) "离开" else "留在网页") } }
    }
    DemoSection("不同域名、不同入口") {
        AppButton("自家网站：全部方法") { Router.openWeb("https://h5.example.com/activity", scene = WebScenes.ACTIVITY.id) }
        AppButton("普通网站：只有基础方法", variant = ButtonVariant.Secondary) { Router.openWeb("https://m.baidu.com") }
        AppButton("扫码打开：先确认", variant = ButtonVariant.Secondary) { Router.openWeb("https://m.baidu.com", scene = WebScenes.SCAN.id) }
        AppButton("不支持的地址", variant = ButtonVariant.Secondary) { Router.openWeb("file:///sdcard/a.html") }
    }
}

private fun methodHtml(methods: List<Pair<String, String>>, topics: List<String>): String = """
<!DOCTYPE html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>JS 方法</title>
<style>body{font:14px/1.5 sans-serif;margin:12px;color:#222;background:#fff}#log{position:sticky;top:0;padding:10px;background:#f3f4f6;border-radius:8px;word-break:break-all;white-space:pre-wrap}
button{display:block;width:100%;margin:6px 0;padding:10px;border:0;border-radius:8px;background:#eaf0ff;color:#2f6bff;text-align:left;font-size:14px}small{color:#666}</style></head>
<body><div id="log">点下面的方法试试</div>
${methods.joinToString("") { (name, hint) -> "<button onclick=\"run('$name')\">$name<br><small>${hint.replace("<", "&lt;")}</small></button>" }}
<script>
var P={'ui.toast':{text:'你好'},'ui.confirm':{title:'继续吗？',message:'来自网页'},'page.setTitle':{title:'新标题'},'page.confirmLeave':{message:'填写的内容还没有提交'},'page.open':{url:'carai://post_detail?id=p1'},
'system.share':{text:'CarAI'},'system.copy':{text:'CarAI'},'system.vibrate':{type:'success'},'device.dial':{phone:'4000000000'},'app.openPage':{page:'settings'},'app.track':{name:'web_demo'}};
function log(t){document.getElementById('log').textContent=t}
function run(m){if(!window.carai)return log('carai 还没有准备好');
carai.call(m,P[m]).then(function(r){log(m+' → '+JSON.stringify(r))},function(e){log(m+' 失败：'+e.code+' '+e.message)})}
function start(){${topics.joinToString("") { "carai.on('$it',function(d){console.log('$it',d);if(window.ready)log('事件 $it：'+JSON.stringify(d))});" }}setTimeout(function(){window.ready=1},500)}
window.carai?start():window.addEventListener('caraiready',start);
</script></body></html>
"""
