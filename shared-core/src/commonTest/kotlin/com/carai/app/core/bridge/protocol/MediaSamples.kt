// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRMediaModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object MediaSamples {
    const val PICK_IMAGES_PARAMS = """{"source": "album", "maxCount": 3, "maxSide": 1920, "quality": 80}"""
    const val PICK_IMAGES = """{"ok": true, "images": [{"path": "/c/1.jpg", "width": 1080, "height": 720, "size": 2048, "mimeType": "image/jpeg"}]}"""
    const val PICK_VIDEOS_PARAMS = """{"source": "album", "maxCount": 1, "maxBytes": 104857600, "maxSeconds": 60}"""
    const val PICK_VIDEOS = """{"ok": true, "videos": [{"path": "/p/a.mp4", "cover": "/p/a.jpg", "width": 1080, "height": 1920, "durationMs": 9000, "size": 5000, "mimeType": "video/mp4"}]}"""
    const val SAVE_TO_ALBUM_PARAMS = """{"path": "/a.jpg"}"""
    const val SAVE_TO_ALBUM = """{"ok": true}"""

    fun channel() = FakeNativeChannel()
        .onAsync("KRMediaModule.pickImages") { _, emit -> emit(PICK_IMAGES) }
        .onAsync("KRMediaModule.pickVideos") { _, emit -> emit(PICK_VIDEOS) }
        .onAsync("KRMediaModule.saveToAlbum") { _, emit -> emit(SAVE_TO_ALBUM) }
}
