# 对标理想 / 蔚来 / 特斯拉 / 小鹏 App：还差哪些底座功能

2026-12 盘点。只参考功能分区和做法，不用对方的素材与文案。

**资料来源的限制**：应用商店和车媒的原网页在开发环境里打不开，下面的依据来自搜索结果摘要，没有逐页核对，也没有在真机上看过对方的 App。标「未查到」的是按常见做法设计的。

## 1. 差距与进度
| # | 功能 | 谁有（依据） | 我们原来 | 放进底座的做法 | 进度 |
|---|---|---|---|---|---|
| 1 | 车型能力差异、座椅 / 方向盘加热、除霜、电池预热、宠物 / 露营模式、哨兵开关 | 特斯拉快捷指令含除霜、露营、宠物模式 [1]；蔚来手册含远程空调、电池预热、座椅加热 [2]；理想宠物模式 [3] | 所有车显示同样的按钮，只有门窗空调 | 车辆自带能力清单，不支持的不显示、也下发不了 | 已完成：`VehicleFeature`，控车页「加热与除霜」「车辆模式」 |
| 2 | 用车授权（家人、临时借车） | 特斯拉最多 5 名驾驶员、邀请 24 小时有效、驾驶员不能再授权 [4]；小鹏副账户 [5] | 只有车主自己 | 按权限和有效期授权；被授权的车和自己的车走同一套控车代码 | 已完成：「用车授权」页，「我的车辆」里接受邀请 |
| 3 | 用车场景：一键执行一组操作，可以定时（出发前备车） | 小鹏「推荐场景 / 我的场景」[6] | 一次一个指令 | 场景 = 操作清单 + 可选的定时 | 已完成：「用车场景」页，助手可说「执行上班出发场景」 |
| 4 | 充电统计：每月电量、花费、省了多少 | 特斯拉 Charge Stats，电价可自己改 [7] | 只有充电设置 | 充电记录 + 月度汇总 | 已完成：「充电统计」页，助手可问「上个月充电花了多少钱」 |
| 5 | 行程明细 | 特斯拉 Recent Trips [8] | 只有汇总的行车报告 | 分页列表 + 详情 | 已完成：「行程记录」页，可删除；轨迹图等地图 SDK |
| 6 | 把目的地发到车上 | 特斯拉 Send to Car [8] | 只能打开手机地图 | 选地图时多一项「发送到车」，所有导航入口都有 | 已完成：`rememberMapLauncher` 统一处理 |
| 7 | 车辆系统升级 | 理想支持夜间自动升级 [9]；蔚来下载时 App 收到通知 [10] | 只有 App 自己的升级 | 版本、更新内容、下载、预约安装 | 已完成：「系统升级」页，下载 / 马上安装 / 预约 / 夜间自动升级 |
| 8 | 哨兵事件 | 蔚来守卫模式异常时推送、可远程查看 [2] | 没有 | 事件列表 + 详情，消息可直达 | 已完成：「哨兵记录」页 + 详情 |
| 9 | 桌面快捷方式、充电进度常驻通知 | 特斯拉锁屏显示充电进度 [1]；理想桌面组件 [3] | 没有 | 新原生能力，三端协议一致 | 已完成：长按图标菜单（三端）、场景放到桌面（Android）、充电进度通知（Android 和鸿蒙有进度条，iOS 是文字）。锁屏实时活动和桌面组件没做，原因见 [notify](../modules/notify.md) |

## 2. 看过但这次不做
| 功能 | 原因 |
|---|---|
| 地图内嵌、途经充电规划 | 要地图 SDK 的 Key |
| 蓝牙 / UWB 钥匙、召唤、远程泊车 | 要车企协议和安全认证 |
| 远程看车内外实时画面 | 要视频服务，且涉及车内人员隐私；事件里的录像已支持播放 |
| 换电、家庭能源、充电桩管理 | 与硬件绑定，等有对应产品 |
| 灵动岛、实况窗的界面 | 各端要单独的原生开发（鸿蒙实况窗要申请权限），等产品定样式。桌面小组件已有，见 [widget](../modules/widget.md) |

## 3. 依据
1. [MacRumors：充电实时活动](https://www.macrumors.com/2025/05/28/tesla-supercharging-live-activities/)、[MacRumors：快捷指令](https://www.macrumors.com/2023/08/21/tesla-app-update-adds-apple-shortcuts-actions/)
2. [蔚来 ES8 说明书](https://www.nio.com/cdn-static/www/user-instructions/ES8/index.html)、[蔚来 App Store 页](https://apps.apple.com/app/id1116095987)
3. [IT之家：理想 OTA 8.2](https://www.ithome.com/0/919/045.htm)、[理想 App Store 页](https://apps.apple.com/cn/app/id1370245656)
4. [特斯拉：添加或移除驾驶员](https://www.tesla.com/support/how-add-or-remove-drivers)
5. [小鹏 App Store 页](https://apps.apple.com/cn/app/id1331318404)
6. [新出行：小鹏智慧场景](https://www.xchuxing.com/article/88839)
7. [特斯拉：Charge Stats](https://www.tesla.com/support/tesla-app/charge-stats)
8. [Teslarati：Recent Trips](https://www.teslarati.com/tesla-app-recent-trips)、[Electrek：Trip Planner](https://electrek.co/2023/04/20/tesla-trip-planner-mobile-app/)
9. [同花顺：理想 OTA 8.7.0](https://stock.10jqka.com.cn/20261111/c681691895.shtml)
10. [汽车之家：蔚来 Cedar 更新](https://www.autohome.com.cn/news/202511/1310769.html)
