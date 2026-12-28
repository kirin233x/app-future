# 图片和视频选择 `core.media`

## 上传页面选照片和视频：`pickMedia`
所有上传页面都用 `ui/common/PhotoPicker.kt` 里的这两个方法，数量不在页面里另外判断：
```kotlin
val paths = pickPhotos(graph, overlay, maxCount = photos.remaining)      // 只要照片
val picked = pickMedia(graph, overlay, MediaLimits(maxImages = 9, maxVideos = 1, maxTotal = 9, maxVideoSeconds = 60))
picked.forEach { if (it is PickedVideo) … else … }                       // 按选的先后顺序；取消返回空
```
- Android、iOS 打开自己的选择页 `Pages.MEDIA_PICKER`，直接读系统相册：切换相册、看大图、播放视频、当场拍、按顺序编号、选满提示。
- 鸿蒙普通应用拿不到读相册的权限，用系统选择器，数量、时长、大小的限制一样。照片和视频分两个入口，一次只能选一种。
- 用户只允许看一部分照片时，页面上方有「选择更多」；没有权限时引导去系统设置，回来自动刷新。
- 照片在点「完成」时才压缩复制，iCloud 上的照片会先下载。
- 网页的 `media.uploadImages` 仍用系统选择器。

读相册的底层是 `core.mediaLibrary`（SPI `MediaLibrary`，`available = false` 表示不支持），选择逻辑在 domain 的 `MediaPickerViewModel`，限制规则在 `MediaLimits.refuse`。

## 职责
从相册多选 / 拍照，原生侧压缩（最长边 + JPEG 质量，处理 EXIF 方向）后返回本地文件路径，用于发帖、头像、反馈、违章上传等。也可以选视频、拍视频。上传走 `HttpClient.upload`。

## 入口
`core.media: MediaService`（SPI `MediaPicker`，实现 `NativeMediaPicker` → `KRMediaModule`）

## 对外接口
| 方法 / 类型 | 说明 |
|---|---|
| `suspend pickImages(PickOptions = PickOptions()): AppResult<List<PickedImage>>` | 用户取消 → `AppError.Cancelled` |
| `suspend takePhoto(maxSide = 1920, quality = 80)` | 拍照（先申请相机权限） |
| `PickOptions(source = ALBUM, maxCount = 1, maxSide = 1920, quality = 80)` | `maxCount` 限制 1..9，相机固定 1；`quality` 1..100 |
| `PickedImage(path, width, height, size, mimeType)` | `path` 是 App 缓存目录下的文件；显示用 `AppImage(localImageUrl(path))` |
| `suspend pickVideos(VideoPickOptions()): AppResult<List<PickedVideo>>` | 选视频或拍视频，返回复制到缓存目录的文件和第一帧封面 |
| `VideoPickOptions(source = ALBUM, maxCount = 1, maxBytes = 200 MB, maxSeconds = 60)` | 超过 `maxBytes` 返回失败并提示上限；`maxSeconds` 只限制拍摄，相册里的自己判断 `durationMs` |
| `PickedVideo(path, coverPath, width, height, durationMs, size, mimeType)` | iOS 的 `.mov` 是 `video/quicktime`，上传前确认后端支持 |
| `MediaSource` | `ALBUM` / `CAMERA` |

### 保存到相册
`core.media.saveToAlbum(path)` 保存本地图片；`core.saveImageToAlbum(url)`（uikit）先下载再保存。`overlay.previewImages` 打开的大图长按即可保存，不用自己做。
鸿蒙由系统弹窗确认，不需要权限；iOS 首次使用会申请「添加照片」；Android 10 起不需要权限。

## 用法示例
```kotlin
scope.launch {
    core.media.pickImages(PickOptions(maxCount = 9)).onSuccess { images ->
        val urls = images.map { graph.apiClient.upload<UploadResult>("/files", it.path, "file") }
    }.onFailure { overlay.showError(it) }
}
```

### 上传要不要用队列
| 场景 | 用什么 |
|---|---|
| 页面开着才有意义（头像、评价、反馈配图） | `graph.uploadRepository.image(path, scene, onProgress)`，离开页面就停 |
| 离开页面、断网、杀进程后还要继续（发帖） | `graph.uploads`（`UploadQueue`） |

```kotlin
val file = graph.uploads.keep(group, picked.path)                       // 移到不会被清理的目录；null = 存不下来
graph.uploads.upload(group, file, UploadScene.POST) { progress = it }   // 等结果；取消等待不取消上传，再调一次接着等
graph.uploads.pause(group, file)                                        // 再调 upload 继续
graph.uploads.remove(group, file) / finish(group)                       // 不要了 / 提交成功：取消上传并删除文件
```
- Wi-Fi 同时传 3 张，移动网络 1 张。断网、换账号不算失败；服务器出错退避重试 4 次后标为失败，由用户重试；服务端明确拒绝的不重试。
- 重传时请求头 `Idempotency-Key` 不变，服务端据此只存一份。服务端不支持分片，每次整个文件重传。
- 进程重启后自动继续，暂停的仍是暂停。没有草稿认领的在下次启动时删除，30 天没用的过期。
- App 切到后台后能传多久由系统决定（没有申请后台任务），没传完的下次打开继续。
- 控车、支付不能放进来。完整示例：`ui/community/PostEditorPage.kt`。

## 原生实现
| 端 | 相册 | 相机 | 压缩 |
|---|---|---|---|
| Android | 13+ `ACTION_PICK_IMAGES`（系统照片选择器，无需存储权限），以下 `ACTION_GET_CONTENT` | `ACTION_IMAGE_CAPTURE` + FileProvider | inSampleSize + 缩放 + EXIF 旋转，`cacheDir/picked` |
| iOS | `PHPickerViewController`（无需相册权限） | `UIImagePickerController` | `UIGraphicsImageRenderer`，`Caches/picked` |
| 鸿蒙 | `PhotoViewPicker`（无需权限） | `cameraPicker` | `ImageSource` + `ImagePacker`，`cacheDir/picked` |

直接读相册：Android `AlbumReader.kt`（`MediaStore`，地址是 `content://media/…`）、iOS `KRAlbumReader.m`（`PhotoKit`，地址是 `ph://…`，由 `KRImageHandler` 显示）、鸿蒙返回 `unsupported`。

视频：Android `VideoPicker.kt`、iOS `KRVideoPicker.m`、鸿蒙 `VideoPicker.ets`，用同样的系统选择器和系统相机。

Android 用透明的 `ResultProxyActivity`（`host/HostResults.kt`）接 `onActivityResult`，所以宿主通道（没有 Kuikly 页面）也能用。协议见 [bridge](bridge.md#krmediamodule异步单次)。

## 测试
`FakeMediaPicker`、`FakeMediaLibrary`；`MediaPickerViewModelTest` 覆盖数量限制、换相册、失败后继续；Android 的 `AlbumReaderTest`、`MediaPickerPageTest` 用假的系统相册跑真实代码；`AudioVideoTest` 覆盖选视频；`FoundationTest` 覆盖参数校验、取消、权限、协议解析。

## 注意
- **上架 Google Play**：声明了读取全部照片和视频的权限，要在 Play 后台填写用途说明，审核可能要求改用系统选择器。国内应用商店要在隐私协议里写明。
- 压缩后的文件在缓存目录，上传完可以删；不要把路径长期保存。
- 视频不压缩、不转码：压缩要引入三方库或自己写三端编码，确定要做视频发布时再加。图片裁剪暂未提供。
