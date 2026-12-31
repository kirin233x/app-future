# 3D 模型

**职责**：在页面里显示一个可以转动的 3D 模型，换贴图、开合部件、换背景、点按识别、在模型上放标签。引擎：Android / iOS 用 Filament，鸿蒙用系统的 ArkGraphics 3D，三端共用同一份模型。

用在两处，都是同一台示例车模（`CAR_MODEL`），上线前要换：

| 页面 | 内容 |
|---|---|
| 爱车页（`VehicleDashboard`） | 车辆名、续航、电量、异常提醒盖在画面上；控车按钮、空调、位置在下面的卡片里 |
| 工具箱「3D 车模」（`CarModelDemoPage`） | 开关车门（模拟）、涂装、换场景 |

爱车页的排法在 `CarStagePage`：画面从屏幕最上面铺下来；手指在画面上转车、缩放，在卡片上滚动页面；顶栏一开始全透明，往上滑才慢慢有底色；宽屏时画面固定在左边。

模型和场景怎么做，见 [车模规范](../guide/car-model-spec.md)。

> **验证情况**：
> - Android：编译通过；页面、手势、标签、贴图合成有自动化测试（渲染用假的代替）。
> - iOS：编译通过；渲染核心在电脑上真实出过图。
> - 鸿蒙：对照系统接口定义编写，投影公式和类型做过检查，用户已在真机上跑起来，先后报过读图失败、只有背景没有车。现在按几种地址写法逐个试（`SceneFiles`），场景图和涂装读不出来都不影响看车；模型地址不对时引擎只给一个空场景、不报错，所以加载后会数零件，是空的就换下一种地址。真机日志已确认安装包里的图片要用 `OhosRawFile://` 读，`$rawfile` 读不出来；模型改用同一种写法后还没有真机确认。排查时在日志里搜 `scene3d`，会写明哪种写法成功、每种失败的原因。
> - 帧率、内存、发热、实际画面要在三端手机上看。

## 分层

| 层 | 位置 | 内容 |
|---|---|---|
| 描述 | `core.scene3d.SceneSpec.kt` | 场景、镜头、开合、贴图、标签点的数据，三端协议用的就是它们 |
| 组件 | `uikit.components.media.Scene3D` | 不认识「车」，只认识节点和材质 |
| 业务 | `domain.vehicle.livery` | `CarModel` 读车模清单，`LiveryDesign` 是一套涂装，`LiveryEditor` 管编辑和撤销 |
| 原生 | Android `view/scene3d/`、iOS `Scene3D/`、鸿蒙 `views/scene3d/` | 每端三块：镜头、贴图合成、渲染 |

## 用法

```kotlin
val scene = rememberScene3DState()
val model = remember(scene.manifest) { scene.manifest?.let(CarModel::parse) }

Scene3D(
    "scene3d/demo_car",                              // 安装包里的目录，或下载到本地的绝对路径
    SceneStyle("scene3d/env/night", "skybox"),       // 光照 + 背景：skybox / transparent / #RRGGBB
    Modifier.fillMaxSize(), scene,
    rotations = model?.rotations(open = setOf("door_l")).orEmpty(),   // 改了就播放开合动画
    texture = model?.let(design::toTexture),                          // 改了就换涂装
    anchors = model?.anchors.orEmpty(),
) { node -> model?.panelAt(node) }                   // 点中了哪个面

if (scene.error != null) CarSideArt()                // 设备不支持：一定要有平面图兜底
scene.anchors["door_l"]                              // 标签放哪里（dp）；scene.moving 时先藏起来
scene.pick(x, y)                                     // 拖图片松手时查落在哪个面
```

## 规则

- **必须处理 `scene.error`**：老设备、模拟器、模型损坏都会走到这里，不能留白。
- 模型和场景目录来自安装包或自己下载的文件，不要直接用服务端给的路径。
- 涂装只存 `LiveryDesign`（底色、图片、位置），不存合成后的大图；换车型、换分辨率都能重新生成。
- 一个页面只放一个 3D 视图。放进列表时，滑出屏幕会被回收，滑回来要重新加载；`CardColumn` 只有几张卡片，用 `beyondBoundsItemCount` 全部留着。长列表里不要放。
- 手指从画面上开始滑，永远是转车，不会滚动外层列表。所以画面不能占满整屏，要给手指留出滚动的地方（`CarStagePage` 最多 72%）。
- 车竖着、从上往下看时也要完整露出来：画面里车的上下各留半个屏幕宽，上面的文字用 `StageArea.top` 让开（`centerCarBelow`）。
- 盖在画面上的文字、渐变不挡手指。按钮可以直接放在画面上：Kuikly 会把触摸同时发给按钮和下面的原生视图，`Scene3D` 已经挡掉多出来的那次 `onTap`，不用自己处理。
- 盖在画面上的文字放进 `FadeOnScroll`，往上滑时淡出，不和顶栏叠在一起。
- 天空盒要和页面融为一体：浅色用 `env/bright`（背景就是浅色页面的底色），深色用 `env/night`，边缘再叠一层到 `AppColors.pageBg` 的渐变，`CarStage` 已经按深浅色选好。背景上要放文字，不能有灯箱和明显的地平线：`environments.mjs` 里用 `sky` 单独画背景，不影响车漆上的反光。
- 车上的文字用 `CarCallouts`（`ui/car/CarStage.kt`）：竖线从部件拉到车顶上方，文字排成一行、互相让开，不压在车身上。不要直接把标签放在部件的位置。
- 换车时 `CarStage(vin, …)` 自己播动画：前一辆往前开走，新的从后面开进来，角度回到默认。用的是 `Scene3D(move = SceneMove(..))`；示例车模的车轮不是单独的节点，不会转，正式车模要把四个车轮分开。
- 车动不动只看车况：`status.openParts(now)` 变了才改 `rotations`，不能点了就直接播动画。现在只有后备箱会动；车况和指令里**没有单个车门**，要先和后端定。

## KRScene3DView 协议

| 类型 | 名称 | 说明 |
|---|---|---|
| 属性 | `animate` | 1 / 0，系统开了「减少动效」时为 0；要先于其他属性设置 |
| | `model` | 目录，里面是 `model.glb` 和 `model.json`；`/` 开头从本地读，否则从安装包读。原生端等同一批属性设置完再加载 |
| | `scene` | `SceneStyle`；目录里是 `ibl.ktx`、`skybox.ktx`、`env.json` |
| | `camera` | `SceneCamera`；第一次或 `jump` 为真直接到位，其他时候转过去 |
| | `move` | `SceneMove`；整个模型开走、开进来，沿直线移动，镜头角度和背景不变。`to`、`from` 单位米，`from` 没有时从现在的位置开始；`speedUp` 为真用时间的三次方，否则反过来 |
| | `rotations` | `SceneRotation[]`；0.7 秒，慢起慢停 |
| | `texture` | `SceneTexture`；连续更新时只保证画最后一次 |
| | `anchors` | `SceneAnchor[]` |
| 事件 | `onReady` | `{manifest}`，`model.json` 原文；此时姿势和涂装已经就位 |
| | `onError` | `{message}` |
| | `onTap` | `{node}`，空白处为空串 |
| | `onAnchors` | `{moving, items: [{id, x, y, visible}]}`，单位 dp；开始动时只有 `moving: true` |
| 方法 | `pick` | 参数 `"x,y"`（dp），回调 `{node}` |

**镜头**（三端数值必须一致）：模型 Y 轴朝上，车头朝 +Z，车的左侧朝 +X。`yaw` 0 = 正前方，90 = 车的左侧；`pitch` 限制在 1–75 度。竖直视角 32 度，画面比 1.3:1 更窄时放宽，保证车头车尾都在画面里。拖动 1dp 转 0.35 度。标签点与镜头方向的夹角余弦小于 -0.15 时算看不见。

**贴图合成**（三端算法必须一致）：先涂满 `color`，再按顺序画每一层。图片等比缩放到刚好盖满 `area` 算 1 倍，再乘 `scale`；中心放在 `area` 的 (`x`, `y`)，顺时针转 `rotation` 度；只画 `clip` 之内。图片长边超过 1024 先缩小，读不出来就跳过。

**出帧**：只有转动、动画、加载、点按时才画，停下就不画。App 退到后台时停止。

## 各端差异

| | Android / iOS | 鸿蒙 |
|---|---|---|
| 引擎 | Filament 1.72.0，安装包增加约 3 MB（Android arm64，压缩后） | 系统自带，不增加 |
| 车漆颜色 | 两端相同 | 光照算法不同，会略有差别；太阳亮度是按比例换算的，要在真机上调 |
| 纯色车漆 | 合成一张纯色图 | 直接调材质颜色，不生成图片 |
| 带图片的涂装 | 合成后直接传给显卡 | 要先存成临时文件，拖滑块时更新会慢一些；文件读不出来时退回底色并写日志（`scene3d paint failed`），不影响看车和控车 |
| 场景的反光图、背景图 | 随场景一起加载 | 读不出来时背景透明、没有反光，车照常显示，日志 `scene3d environment failed` |

示例车模和四个场景另占约 8 MB，换正式车模时一起替换，或者改成下载。

## 测试

- 镜头、贴图合成：`androidApp` 的 `OrbitCameraTest`、`SceneCanvasTest`。
- 模型文件声明了默认场景：`ModelFileTest`。
- 爱车页（画面上滑动只转车、卡片上滑动只滚页面、滚动时不出帧、滑远再回来不重新加载、点车不跳转、每个角度都不被挡住、控车先确认）：`CarStageTest`。
- 换车（前一辆开走、新的开进来、回到默认角度、不重新加载）：`CarStageTest`、`OrbitCameraTest`。
- 工具箱的演示页（开关门、标签不重叠不压部件、拖图片、换场景、不动时不出帧、设备不支持）：`CarModelPageTest`。
- 清单、涂装、撤销：`shared-domain` 的 `LiveryTest`、`LiveryEditorTest`。
- 真实画面：`tools/car-model/render.mjs` 在电脑上用 iOS 同一份渲染核心出图，写法见 [车模规范](../guide/car-model-spec.md) 第 7 节。

真机清单：① 选一张自己的照片贴到车门，图清楚、反光正常；② 点标签开关车门，标签位置准；③ 连续转动 1 分钟，不掉帧、不明显发热；④ 退到后台再回来，画面还在；⑤ 换四个场景，内存不持续上涨。
