# 页面预览：不用手机就能看到页面

`scripts/preview.sh` 用 Robolectric 在 JVM 上运行**真实的** Kuikly 页面（Android 渲染引擎 + 共享代码 + Mock 接口）并截图，约 30 秒。改完 UI 先看图，再上真机。

```bash
scripts/preview.sh 'home?tab=me' 'component_demo?id=icons'
```

图片输出到 `androidApp/build/previews/`（2 倍图，786×1704；坐标单位是 dp，= 图片像素 ÷ 2）。

页面后面可以跟动作，用空格分隔，按顺序执行：

| 动作 | 作用 |
|---|---|
| `size:890x626` | 改窗口大小，模拟折叠 / 展开 / 旋转（页面不重建）；一开始就用这个尺寸则设环境变量 `SIZE` |
| `fold:half,x,y,w,h` | 上报铰链状态 `none / closed / half / open` 与折痕位置（dp） |
| `tap:x,y` | 点击（dp） |
| `swipe:x1,y1,x2,y2` | 滑动 |
| `back` | 按返回键 |
| `down:x,y` / `move:x,y` / `up` | 按住、拖动、松手分开执行，中间可以 `wait` / `shot`，用来看长按和拖动中途的样子 |
| `hold:x1,y1,x2,y2` | 滑动后不松手，用来截按住时的样子（拖动中的抽屉、索引气泡） |
| `pinch:x,y,from,to` | 双指缩放：以 (x,y) 为中心，两指间距从 from 变到 to |
| `keyboard:300` | 模拟软键盘弹起 300dp（截图里是灰块），`keyboard:0` 收起；先 `tap` 输入框（输出「没有监听键盘高度」说明它漏挂了 `reportKeyboard`）。例：`tap:200,600 keyboard:300 shot:typing` |
| `offline:1` | 断网：之后的请求都失败，`offline:0` 恢复。看首次加载失败、刷新失败时的画面 |
| `perf:名称` … `perf` | 计量这一段每帧发给原生的指令数、两个线程的耗时（名称用英文）。例：`perf:scroll swipe:200,700,200,200 wait:900 perf`。滑动中的单帧指令应在几十以内；耗时只用来前后对比，不代表真机帧率 |
| `a11y` | 列出读屏软件能看到的元素：能不能点、角色、名称、大小，见 [accessibility](accessibility.md) |
| `wait:毫秒` | 推进时间。动画中途截图：`tap:200,300 wait:80 shot:mid wait:400 shot:end` |
| `shot:名字` | 截图；没有 shot 时在最后自动截一张 |
| `name:前缀` | 改文件名前缀 |

环境变量：`THEME=dark` 深色；`GUEST=1` 未登录、未同意协议（默认已登录并同意全部协议）；`UI_LANG=en` 英文；`SKIN=night|lava|teal` 主题包；`FONT=small|standard|large|xlarge` 字号；`OUT=目录`。

**与真机的差别**：网络图片用渐变色块代替（文件名以 `fail` / `loading` 开头时模拟失败 / 加载中）；视频用色块模拟（地址含 `invalid` 时模拟失败）；网页只能看外壳，内容不渲染；MMKV 换成内存实现；定位、相机、生物识别等原生能力不可用；系统模糊可能不生效。iOS / 鸿蒙的渲染差异仍需真机确认。
实现：`androidApp/src/test/.../preview/`：动作在 `PagePreviewTest`，打开页面、手势、推进时间在 `PageTest`。
