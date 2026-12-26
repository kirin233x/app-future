# 录音与播放 `core.recorder` / `core.player`

## 职责
录音成文件（带实时音量，可画声波）、播放音频。语音留言、反馈里的语音、车主社区的语音都用它。视频播放用组件 `AppVideo`，选视频和拍视频见 [media](media.md)。

全 App 同时只有一路录音、一路播放：播新的会停掉旧的，开始录音会停掉播放。

## 对外接口
| 接口 | 说明 |
|---|---|
| `suspend recorder.record(maxMs = 60_000): AppResult<RecordedAudio>` | 申请麦克风权限并开始录，直到 `stop()` 或录满才返回 |
| `recorder.stop()` | 录完了，`record` 返回文件 |
| `recorder.state: StateFlow<Recording?>` | 没在录时是 null；`durationMs`、`level`（音量 0..1，每 100 毫秒更新） |
| `RecordedAudio(path, durationMs, size, mimeType)` | 缓存目录里的 AAC（`.m4a`，单声道 44.1 kHz、64 kbps，一分钟约 0.5 MB） |
| `suspend player.play(source): AppResult<Unit>` | 本地路径或 http(s) 地址；播完、被停、被顶掉时返回 |
| `player.pause()` / `resume()` / `seekTo(ms)` / `stop()` | 没在播时什么都不做 |
| `player.state: StateFlow<Playback?>` | `source`、`positionMs`、`durationMs`、`paused` |

**取消就是取消协程**：`record` / `play` 在页面的 `rememberSafeScope()` 里调，离开页面时录音自动停止并删掉文件，播放自动停止，不用另外写清理代码。

## 用法示例
```kotlin
val recording by core.recorder.state.collectAsState()          // 画声波、显示时长
var job by remember { mutableStateOf<Job?>(null) }

// 按下
job = scope.launch {
    core.recorder.record().onSuccess { send(it) }.onFailure { overlay.toast(it.userMessage) }
}
core.recorder.stop()     // 松手：发送
job?.cancel()            // 上滑：取消，不留文件

// 列表里判断是不是正在播这一条
val playing = core.player.state.collectAsState().value?.source == message.audioUrl
```
完整例子：工具箱 → 系统与媒体（`demo/AudioVideoSection.kt`）。

## 失败的情况
| `code` | 原因 |
|---|---|
| `busy` | 已经在录 |
| `interrupted` | 来电、被别的 App 占用麦克风 |
| `too_short` | 刚开始就停了 |
| `failed` | 麦克风打不开、音频地址无效 |

没有权限返回权限错误，用户在授权弹窗里已经松手的返回 `AppError.Cancelled`。

## 原生实现（`KRAudioModule`）
| 端 | 录音 | 播放 | 被打断 |
|---|---|---|---|
| Android | `MediaRecorder` | `MediaPlayer` | 音频焦点 |
| iOS | `AVAudioRecorder` | `AVPlayer` | `AVAudioSessionInterruptionNotification` |
| 鸿蒙 | `AVRecorder` | `AVPlayer` | 系统自动暂停，监听状态 |

进度和音量由共享层定时查询，原生不主动推送。协议见 [bridge](bridge.md#kraudiomodule异步单次)。

## 注意
- 不支持后台录音和后台播放，需要时要加三端的后台声明。
- 文件放在 `cacheDir/audio`，计入存储空间的「临时文件」，过期自动清理；要长期保存就先上传。
- 录音是个人信息，隐私协议里要写明用途。

## 测试
`FakeAudioEngine`；`AudioVideoTest`。
