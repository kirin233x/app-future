package com.carai.app.ui.demo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.scene3d.SceneCamera
import com.carai.app.core.scene3d.SceneStyle
import com.carai.app.domain.vehicle.livery.CarModel
import com.carai.app.domain.vehicle.livery.LiveryEditor
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.car.CAR_MODEL
import com.carai.app.ui.car.CarCallouts
import com.carai.app.ui.car.CarSideArt
import com.carai.app.ui.common.pickPhotos
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.LoadingView
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SegmentedControl
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.media.Scene3D
import com.carai.app.uikit.components.media.Scene3DState
import com.carai.app.uikit.components.media.rememberScene3DState
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.LocalWindowInfo
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 车模演示的三种玩法 */
private enum class CarTab(val title: String) { STATUS("车况"), LIVERY("涂装"), SCENE("场景") }

/** 3D 车模：点车上的标签开关车门、把图片拖到车身上做涂装、换天空盒。车控是模拟的，不发指令 */
@Page(Pages.DEMO_CAR_MODEL)
internal class CarModelDemoPage : AppPage() {
    @Composable
    override fun Content() {
        val scene = rememberScene3DState()
        val model = remember(scene.manifest) { scene.manifest?.let(CarModel::parse) }
        val editor = remember { LiveryEditor(CarPaints.first().hex, "door_l") }
        val livery by editor.state.collectAsState()
        val drag = remember { LiveryDrag() }
        var tab by remember { mutableStateOf(CarTab.STATUS) }
        var place by remember { mutableIntStateOf(0) }
        var open by remember { mutableStateOf(emptySet<String>()) }
        var busy by remember { mutableStateOf(emptySet<String>()) }
        val scope = rememberSafeScope()
        val overlay = LocalOverlay.current
        val wide = LocalWindowInfo.current.canSplit

        fun add(image: String, panel: String?, scale: Float) {
            if (panel == null) overlay.toast("放到车身漆面上才能贴")
            else if (!editor.add(image, panel, scale)) overlay.toast("最多贴 12 张，先删掉几张")
        }

        val stage: @Composable (Modifier) -> Unit = { modifier ->
            Box(modifier.clipToBounds().then(drag.stage())) {
                Scene3D(
                    CAR_MODEL,
                    SceneStyle(CarPlaces[place].environment, CarPlaces[place].background),
                    Modifier.fillMaxSize(),
                    scene,
                    camera = remember(model) { SceneCamera(model?.target ?: listOf(0f, 0.5f, 0.2f)) },
                    rotations = remember(model, open) { model?.rotations(open).orEmpty() },
                    texture = remember(model, livery.design) { model?.let(livery.design::toTexture) },
                    anchors = model?.anchors.orEmpty(),
                ) { node -> if (tab == CarTab.LIVERY) model?.panelAt(node)?.let { editor.select(it.id) } }
                when {
                    scene.error != null || (scene.manifest != null && model == null) -> Unavailable(scene)
                    model == null -> LoadingView(Modifier.align(Alignment.Center))
                    tab == CarTab.STATUS -> CarCallouts(scene, carPartCallouts(open, busy) { id ->
                        scope.launch {
                            busy = busy + id
                            delay(800)
                            busy = busy - id
                            open = if (id in open) open - id else open + id
                        }
                    }, onPhoto = true)
                }
            }
        }
        val controls: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier.background(AppColors.cardBg).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = (bottomInset + 8).dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SegmentedControl(CarTab.entries.map { it.title }, tab.ordinal, Modifier.fillMaxWidth()) { tab = CarTab.entries[it] }
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    item(key = tab) {
                        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                            when (tab) {
                                CarTab.STATUS -> StatusPanel(model, open)
                                CarTab.LIVERY -> LiveryPanel(
                                    livery,
                                    editor,
                                    drag,
                                    onAdd = { image, scale -> add(image, livery.panel, scale) },
                                    onPick = {
                                        scope.launch {
                                            val photo = pickPhotos(graph, overlay, 1).firstOrNull() ?: return@launch
                                            if (photo !in drag.photos) drag.photos += photo
                                            add(photo, editor.state.value.panel, 1f)
                                        }
                                    },
                                    onDrop = { image, scale, x, y -> scope.launch { add(image, model?.panelAt(scene.pick(x, y))?.id, scale) } },
                                )
                                CarTab.SCENE -> ScenePanel(place) { place = it }
                            }
                        }
                    }
                }
            }
        }

        Box(Modifier.fillMaxSize().background(AppColors.pageBg).then(drag.root())) {
            Column(Modifier.fillMaxSize()) {
                AppTopBar("3D 车模", topInset)
                if (wide) {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        stage(Modifier.weight(1f).fillMaxHeight())
                        controls(Modifier.weight(0.62f).fillMaxHeight())
                    }
                } else {
                    stage(Modifier.weight(1f).fillMaxWidth())
                    controls(Modifier.height((332 + bottomInset).dp).fillMaxWidth())
                }
            }
            drag.Ghost()
        }
    }

    /** 设备不支持 3D 或文件损坏：换成平面图，其余功能照常用 */
    @Composable
    private fun Unavailable(scene: Scene3DState) {
        Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            CarSideArt(Modifier.fillMaxWidth())
            Text("这台设备暂时显示不了 3D 车模", style = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary))
            Text(scene.error ?: "车模清单的版本不支持", style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textHint), maxLines = 3)
        }
    }
}
