# 开屏广告与首页弹窗 `graph.promotions`

## 职责
展示自己运营后台下发的开屏图和首页活动弹窗：拉取、提前下载、控制时间段和次数。没有接第三方广告平台。

## 什么时候展示
| | 开屏 | 弹窗 |
|---|---|---|
| 用哪次的内容 | **上次**启动时下载好的，所以不等网络、不拖慢打开 | 这次启动刚拉到的，下线的不会再弹 |
| 每次启动 | 最多一个，盖在主页上面，主页在下面照常加载 | 最多一个，开屏结束后才弹 |
| 不展示 | 首次安装；从外部链接、快捷方式进到指定 Tab；没到时间、次数用完；图没下完 | 同左；必须升级时；拉取失败时 |
| 和升级提示同时出现 | 不影响 | 排在升级提示后面；正在显示时来了别的弹窗就关掉让位，算展示过 |

只在冷启动时展示，从后台切回来不展示。用户同意隐私协议之前不拉取。

## 后端接口
`GET /app/promotions` → `{splash: [..], popups: [..]}`，两个列表都按优先级排好，App 展示第一条符合条件的。每一条：

| 字段 | 说明 |
|---|---|
| `id` | 唯一；次数按它统计，换了内容又想重新计数就换 id |
| `imageUrl` | https。开屏建议 1080×2340，主体放中间（不同屏幕会裁掉四边）；弹窗 3:4 |
| `link` | `carai://` 或 `https://`，空 = 不能点 |
| `imageBytes` | 图片文件的字节数，建议都填。对不上的不展示：没下完，或连着要登录的 Wi-Fi 时下到的是网页 |
| `title` | 图片说明，给读屏用 |
| `isAd` | 商业广告填 true，会显示「广告」标识（法规要求）；自己的活动不用 |
| `startMs` / `endMs` | 生效时间，0 = 不限；用服务器校准过的时间判断 |
| `maxTimes` / `intervalHours` | 一共最多几次（0 = 不限）/ 两次间隔几小时（默认 24） |
| `seconds` | 开屏停留几秒，默认 3，随时可以跳过 |

活动可以提前下发（`startMs` 在未来），图片会先下好，到时间直接展示。

## 实现
- `domain/promotion/PromotionCenter`：全部规则。`takeSplash()` 取开屏内容，`popup` 是现在该弹的。
- `ui/main/HomePromotions.kt`：接到主页，点击打开链接、上报埋点（`splash`、`splash_skip`、`home_popup`）。
- 启动任务：`promotions`（首页画完后拉配置）、`splash_images`（空闲时下载图片），见 [startup](startup.md)。
- 图片在 `cacheDir/splash`，下线后自动删除；系统清理了也没关系，下次会重新下载。

## 组件（可以单独用）
```kotlin
SplashScreen(localImageUrl(path), onFinish = { splash = null }, isAd = true) { openLink(link) }
if (overlay.imagePopup(imageUrl)) openLink(link)      // 不会和确认框叠在一起，优先级最低
```

## 改成接广告平台
广告平台的 SDK 自己负责加载、展示和计费，不能用这里的图片组件。接的时候：SDK 初始化写成启动任务（`needsPrivacy = true`），开屏由宿主用原生界面展示，再单独设计。

## 测试
`PromotionTest`：下次启动才展示、半张图不展示、时间段、次数、下线清理。
