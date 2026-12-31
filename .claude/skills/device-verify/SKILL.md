---
name: device-verify
description: "在本机的模拟器或真机上安装、打开页面、截图、看日志，确认功能真的能用。做完业务、改了三端原生代码、发版前用；用户说「装到手机上看看」「真机验证」「鸿蒙跑一下」时用。只看 Kuikly 页面样子用 scripts/preview.sh 更快。"
---

# 真机和模拟器验证

编译通过不等于能用。这个工程的 iOS 和鸿蒙从来没有系统地在真机上跑过，遇到问题先怀疑代码，再怀疑环境。

## 1. 先看有什么设备
```bash
adb devices; xcrun simctl list devices booted; hdc list targets
```
没有就告诉用户要插哪台设备或打开哪个模拟器，先做能做的端。`adb` 在 Android SDK 的 `platform-tools/`，`hdc`、`hvigorw` 在 DevEco 的安装目录里，找不到时按 `local.properties` 的 `sdk.dir` 和 `OHOS_SDK_HOME` 去找。

## 2. 安装、打开、截图、看日志
| | Android | iOS 模拟器 | 鸿蒙 |
|---|---|---|---|
| 编译 | `./gradlew :androidApp:installDebug` | `scripts/verify_ios.sh` | `./ohosApp/build_shared.sh`，再在 `ohosApp/` 里 `hvigorw assembleHap`（要先在 DevEco 配好签名） |
| 安装 | 上一步已装 | `xcrun simctl install booted iosApp/build/Build/Products/Debug-iphonesimulator/iosApp.app` | `hdc install <hap 文件>` |
| 启动 | `adb shell am start -n com.carai.app/com.carai.app.android.MainActivity` | `xcrun simctl launch booted com.carai.app` | `hdc shell aa start -a EntryAbility -b com.carai.app` |
| 打开页面 | `adb shell am start -a android.intent.action.VIEW -d 'carai://页面名?参数'` | `xcrun simctl openurl booted 'carai://页面名?参数'` | `hdc shell aa start -U 'carai://页面名?参数'` |
| 截图 | `adb exec-out screencap -p > a.png` | `xcrun simctl io booted screenshot a.png` | `hdc shell snapshot_display -f /data/local/tmp/a.jpeg`，再 `hdc file recv` |
| 点击 | `adb shell input tap x y` | 让用户点 | `hdc shell uitest uiInput click x y` |
| 日志 | `adb logcat -d`，过滤 `KRException`、`FATAL` | `xcrun simctl spawn booted log show --last 5m --predicate 'eventMessage CONTAINS "[CarAI]"'` | `hdc shell hilog -x`，过滤 `CarAI` |

iOS 和鸿蒙的命令写这份说明时没有在真机上试过。第一次用时哪条不对，**改好后更新这张表**。

链接只能打开 `Pages.kt` 里 `exported = true` 的页面，别的页面从入口点进去。

## 3. 验证
1. 列出要验证的条目：迁移规格的「验收清单」，或 `docs/TESTING.md` 第 5 节相关的行。
2. 每条都要有证据：截图用 Read 打开看，再查这段时间的日志有没有异常。没有崩溃不等于正常。
3. 和老 App 对比时，并排看同一个状态，区分「故意改的样式」和「漏掉的功能」。
4. 至少走一遍：断网、杀掉 App 重开、切到后台再回来、深色、最大字号。

**控车、下单、支付、注销、发短信，接了真接口后只能由用户操作**，你只负责看结果。截图里有手机号、车牌、位置时，不放进仓库。

## 4. 汇报
| 条目 | Android | iOS | 鸿蒙 |
|---|---|---|---|

每格写「通过 / 不对：现象 / 没测：原因」。发现的问题先列出来，再问用户要不要现在修。
