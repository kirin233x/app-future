# 底座补充进度（临时文件，全部完成后删除）

中断后从第一个未勾选项继续。每项单独提交到 master；提交前跑 `scripts/verify.sh`。

已确认的决定：
- 快速验证 = 敏感操作验证：后端发挑战码，手机用系统密钥签名；不做扫码授权、不动登录。
- 启动编排只做框架，不做蓝牙能力。**后台拉起（小组件、推送、蓝牙）只初始化用得到的部分**。
- 开屏广告由自己后台下发，先用模拟接口，不接第三方 SDK。
- 小组件三端原生写，显示车况，点击进 App；共享层统一写数据。
- 分享渠道 SDK 未接时返回 unsupported；图片缓存三端用的不是 coil3，按实际的图片库统计。
- 不新增三方依赖。

顺序：
- [x] 1 DeviceInfo：deviceId、versionCode、userAgent、品牌 / 渠道
- [x] 2 日志落盘、轮转、反馈打包上传
- [x] 3 存储统计与清理（含图片缓存）+ 清理页面
- [x] 4 启动任务编排 + 按场景初始化
- [x] 5 录音 / 播放 `core/audio`、`pickVideos`
- [x] 6 分享 `core/share` + 海报
- [x] 7 敏感操作验证（挑战码 + 签名）
- [x] 8 开屏广告、开屏弹窗
- [x] 9 桌面小组件
- [x] 11 鸿蒙问题（用户 12-26 追加，前面的任务做完后修，在第 10 项之前做）：
  1. 编译报错 `Bytecode HAR [@kuikly-open/render] not supported when useNormalizedOHMUrl is not true`
  2. `KRKVModule.ets:57:16` 报 `Object is possibly 'undefined'`，同类写法一起查
  3. 宽屏手机上布局错位：服务 Tab 图标和文字错位、助手右边的说明跑到屏幕外、toast 错位，类似的一起查
- [ ] 10 architecture-check、文档总检查、删除本文件和定时任务
