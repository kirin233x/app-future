# App 图标

低趴的车头，挡风玻璃里一颗星：车里有 AI。蓝色渐变与共享层的品牌色一致。

```bash
node tools/app-icon/generate.js
```

改图形、颜色、大小只改 `generate.js` 顶部，重新运行会覆盖三端的全部图片，并更新 `preview.png`。

| 端 | 图标 | 启动图 |
|---|---|---|
| Android | `mipmap-*/ic_launcher*`（分层 + Android 13 主题图标 + 旧版整图），通知图标 `drawable-*/ic_stat_notify` | `SplashTheme`（12+ 用系统启动页） |
| iOS | `Assets.xcassets/AppIcon`（普通 / 深色 / 着色） | `UILaunchScreen` + `LaunchLogo`、`LaunchBackground` |
| 鸿蒙 | `layered_image.json`（前景 + 背景） | `start_icon`、`start_window_background` |

启动图背景色和共享层 `pageBg` 一致，进首页时不闪。改主题色时一起改：`values*/colors.xml`、`LaunchBackground.colorset`、鸿蒙 `color.json`。
