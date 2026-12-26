package com.carai.app.core

import com.carai.app.core.audio.FakeAudioEngine
import com.carai.app.core.audio.PlayState
import com.carai.app.core.audio.RecordedAudio
import com.carai.app.core.bridge.FakeNativeChannel
import com.carai.app.core.bridge.NativeAudioEngine
import com.carai.app.core.bridge.NativeMediaPicker
import com.carai.app.core.media.FakeMediaPicker
import com.carai.app.core.media.VideoPickOptions
import com.carai.app.core.permission.FakePermissionService
import com.carai.app.core.permission.Permission
import com.carai.app.core.permission.PermissionStatus
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AudioVideoTest {
    private val engine = FakeAudioEngine()
    private val core = CoreGraph.forTest(audioEngine = engine, permissionService = FakePermissionService(mutableMapOf(Permission.MICROPHONE to PermissionStatus.GRANTED)))

    @Test
    fun recordsUntilStopped() = runTest {
        val job = async { core.recorder.record() }
        advanceTimeBy(550)
        val now = assertNotNull(core.recorder.state.value)
        assertEquals(500, now.durationMs)
        assertEquals(0.5f, now.level, "-25 分贝在 -50..0 的正中间")
        assertIs<AppResult.Failure>(core.recorder.record(), "同时只能录一路")
        core.recorder.stop()
        val audio = assertIs<AppResult.Success<RecordedAudio>>(job.await()).value
        assertTrue(audio.path.startsWith(core.files.cacheDir) && "/audio/" in audio.path)
        assertNull(core.recorder.state.value)
        assertEquals(listOf("startRecord", "stopRecord"), engine.calls)
    }

    @Test
    fun stopsAtTheLimit() = runTest {
        val r = assertIs<AppResult.Success<RecordedAudio>>(core.recorder.record(maxMs = 1_000))
        assertEquals(1_000, r.value.durationMs)
    }

    @Test
    fun leavingThePageOrAnInterruptionDiscardsTheFile() = runTest {
        val job = launch { core.recorder.record() }
        advanceTimeBy(300)
        job.cancel()
        runCurrent()
        assertEquals("cancelRecord", engine.calls.last())
        assertNull(core.recorder.state.value)

        engine.interrupted = true
        assertIs<AppResult.Failure>(core.recorder.record())
        assertEquals("cancelRecord", engine.calls.last())
    }

    @Test
    fun playsPausesAndEnds() = runTest {
        val job = launch { core.player.play("/a.m4a") }
        runCurrent()
        core.player.pause()
        assertTrue(assertNotNull(core.player.state.value).paused)
        core.player.resume()
        core.player.seekTo(2_000)
        advanceTimeBy(250)
        assertEquals(2_000, core.player.state.value?.positionMs)
        assertFalse(job.isCompleted)
        engine.play = engine.play.copy(state = PlayState.ENDED)
        advanceTimeBy(250)
        assertTrue(job.isCompleted)
        assertNull(core.player.state.value)
    }

    @Test
    fun aNewSourceReplacesTheOldOne() = runTest {
        val first = launch { core.player.play("/a.m4a") }
        runCurrent()
        val second = launch(start = CoroutineStart.UNDISPATCHED) { core.player.play("/b.m4a") }
        runCurrent()
        assertTrue(first.isCompleted)
        assertEquals("/b.m4a", core.player.state.value?.source)
        assertEquals(listOf("startPlay /a.m4a", "stopPlay", "startPlay /b.m4a"), engine.calls, "旧的退出时不能把新的停掉")
        val recording = launch { core.recorder.record() }
        runCurrent()
        assertTrue(second.isCompleted, "录音时停止播放")
        recording.cancel()
    }

    @Test
    fun audioProtocol() = runTest {
        val channel = FakeNativeChannel()
            .onAsync("KRAudioModule.recordStart") { _, emit -> emit("""{"ok":true}""") }
            .onAsync("KRAudioModule.recordStatus") { _, emit -> emit("""{"ok":true,"ms":1200,"db":-12.5}""") }
            .onAsync("KRAudioModule.recordStop") { _, emit -> emit("""{"ok":true,"ms":1300,"size":9000}""") }
            .onAsync("KRAudioModule.playStatus") { _, emit -> emit("""{"ok":true,"state":"paused","ms":10,"durationMs":1300}""") }
        val native = NativeAudioEngine(channel)
        native.startRecord("/c/audio/x.m4a")
        assertEquals(-12.5f, assertIs<AppResult.Success<*>>(native.recordStatus()).let { (it.value as com.carai.app.core.audio.RecordStatus).db })
        assertEquals(RecordedAudio("/c/audio/x.m4a", 1300, 9000), (native.stopRecord() as AppResult.Success).value)
        assertEquals(PlayState.PAUSED, (native.playStatus() as AppResult.Success).value.state)
    }

    @Test
    fun picksVideos() = runTest {
        val channel = FakeNativeChannel().onAsync("KRMediaModule.pickVideos") { _, emit ->
            emit("""{"ok":true,"videos":[{"path":"/p/a.mp4","cover":"/p/a.jpg","width":1080,"height":1920,"durationMs":9000,"size":5000,"mimeType":"video/mp4"}]}""")
        }
        val video = NativeMediaPicker(channel).pickVideos(VideoPickOptions()).single()
        assertEquals("/p/a.jpg" to 9_000L, video.coverPath to video.durationMs)

        val picker = FakeMediaPicker()
        val media = CoreGraph.forTest(mediaPicker = picker).media
        assertIs<AppResult.Success<*>>(media.pickVideos())
        val error = assertIs<AppResult.Failure>(media.pickVideos(VideoPickOptions(maxBytes = 1024))).error
        assertTrue("1" in error.userMessage, error.userMessage)
        picker.cancel = true
        assertIs<AppError.Cancelled>(assertIs<AppResult.Failure>(media.pickVideos()).error)
    }
}
