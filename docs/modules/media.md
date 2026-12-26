# 图片和视频选择 `core.media`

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
    }.onFailure { if (it !is AppError.Cancelled) overlay.toast(it.userMessage) }
}
```

## 原生实现
| 端 | 相册 | 相机 | 压缩 |
|---|---|---|---|
| Android | 13+ `ACTION_PICK_IMAGES`（系统照片选择器，无需存储权限），以下 `ACTION_GET_CONTENT` | `ACTION_IMAGE_CAPTURE` + FileProvider | inSampleSize + 缩放 + EXIF 旋转，`cacheDir/picked` |
| iOS | `PHPickerViewController`（无需相册权限） | `UIImagePickerController` | `UIGraphicsImageRenderer`，`tmp/picked` |
| 鸿蒙 | `PhotoViewPicker`（无需权限） | `cameraPicker` | `ImageSource` + `ImagePacker`，`cacheDir/picked` |

视频：Android `VideoPicker.kt`、iOS `KRVideoPicker.m`、鸿蒙 `VideoPicker.ets`，用同样的系统选择器和系统相机。

Android 用透明的 `ResultProxyActivity`（`host/HostResults.kt`）接 `onActivityResult`，所以宿主通道（没有 Kuikly 页面）也能用。协议见 [bridge](bridge.md#krmediamodule异步单次)。

## 测试
`FakeMediaPicker`；`AudioVideoTest` 覆盖选视频；`FoundationTest` 覆盖参数校验、取消、权限、协议解析。

## 注意
- 压缩后的文件在缓存目录，上传完可以删；不要把路径长期保存。
- 视频不压缩、不转码：压缩要引入三方库或自己写三端编码，确定要做视频发布时再加。图片裁剪暂未提供。
