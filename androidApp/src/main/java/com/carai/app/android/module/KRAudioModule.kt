package com.carai.app.android.module

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import com.tencent.kuikly.core.render.android.export.KuiklyRenderBaseModule
import java.io.File
import kotlin.math.log10

/**
 * 录音与播放 Module（异步单次）。协议见 docs/modules/bridge.md。
 * 录音和播放都是进程级一份：开始和停止可能来自不同页面的 Module 实例。
 */
class KRAudioModule : KuiklyRenderBaseModule() {
    override fun call(method: String, params: String?, callback: ((Any?) -> Unit)?): Any? {
        val a = ModuleSupport.args(params)
        val ctx = appContext.applicationContext
        when (method) {
            "recordStart" -> recordStart(ctx, a.optString("path"), callback)
            "recordStatus" -> ModuleSupport.reply(callback, recordStatus())
            "recordStop" -> ModuleSupport.reply(callback, recordStop(ctx))
            "recordCancel" -> { val file = recordFile; recordStop(ctx); file?.delete() }
            "playStart" -> playStart(ctx, a.optString("source"), callback)
            "playStatus" -> ModuleSupport.reply(callback, playStatus())
            "playPause" -> player?.pause()
            "playResume" -> player?.start()
            "playSeek" -> player?.seekTo(a.optInt("ms"))
            "playStop" -> playStop(ctx)
            else -> return super.call(method, params, callback)
        }
        return null
    }

    private fun recordStart(ctx: Context, path: String, callback: ((Any?) -> Unit)?) {
        recordStop(ctx)
        val file = File(path)
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
        val result = try {
            file.parentFile?.mkdirs()
            requestFocus(ctx)
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44_100)
            r.setAudioEncodingBitRate(64_000)
            r.setOutputFile(path)
            r.setOnErrorListener { _, _, _ -> interrupted = true }
            r.prepare()
            r.start()
            recorder = r
            recordFile = file
            recordStartedAt = SystemClock.elapsedRealtime()
            interrupted = false
            ModuleSupport.ok()
        } catch (e: Exception) {
            r.release()
            file.delete()
            abandonFocus(ctx)
            ModuleSupport.fail("failed", e.message ?: "无法录音")
        }
        ModuleSupport.reply(callback, result)
    }

    private fun recordStatus() = recorder.let { r ->
        if (r == null || interrupted) ModuleSupport.fail("interrupted", "录音中断了")
        else ModuleSupport.ok("ms" to recordedMs(), "db" to 20 * log10(maxOf(r.maxAmplitude, 1) / 32_767.0))
    }

    private fun recordStop(ctx: Context) = recorder.let { r ->
        val file = recordFile
        val ms = recordedMs()
        recorder = null
        recordFile = null
        if (r == null || file == null) return@let ModuleSupport.fail("idle", "没有在录音")
        // 刚开始就停止时系统会抛异常，文件不可用
        val stopped = runCatching { r.stop() }
        r.release()
        abandonFocus(ctx)
        if (stopped.isSuccess) ModuleSupport.ok("ms" to ms, "size" to file.length())
        else { file.delete(); ModuleSupport.fail("too_short", "录音时间太短") }
    }

    private fun recordedMs() = SystemClock.elapsedRealtime() - recordStartedAt

    private fun playStart(ctx: Context, source: String, callback: ((Any?) -> Unit)?) {
        playStop(ctx)
        val p = MediaPlayer()
        player = p
        ended = false
        p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        var answered = false
        fun answer(ok: Boolean) {
            if (answered) return
            answered = true
            ModuleSupport.reply(callback, if (ok) ModuleSupport.ok() else ModuleSupport.fail("failed", "无法播放"))
        }
        p.setOnPreparedListener { if (player === p) { requestFocus(ctx); prepared = true; p.start() }; answer(true) }
        p.setOnCompletionListener { if (player === p) ended = true }
        p.setOnErrorListener { _, _, _ -> if (player === p) playStop(ctx); answer(false); true }
        try {
            p.setDataSource(source)
            p.prepareAsync()
        } catch (e: Exception) {
            playStop(ctx)
            answer(false)
        }
    }

    private fun playStatus() = player.let { p ->
        if (p == null || !prepared) return@let ModuleSupport.fail("idle", "没有在播放")
        val state = if (ended) "ended" else if (p.isPlaying) "playing" else "paused"
        ModuleSupport.ok("state" to state, "ms" to p.currentPosition, "durationMs" to maxOf(p.duration, 0))
    }

    private fun playStop(ctx: Context) {
        val p = player ?: return
        player = null
        prepared = false
        p.release()
        abandonFocus(ctx)
    }

    /** 让别的 App 先停一下；被来电等打断时暂停播放、中断录音 */
    @Suppress("DEPRECATION")
    private fun requestFocus(ctx: Context) {
        audioManager(ctx).requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
    }

    @Suppress("DEPRECATION")
    private fun abandonFocus(ctx: Context) {
        if (recorder == null && player == null) audioManager(ctx).abandonAudioFocus(focusListener)
    }

    private fun audioManager(ctx: Context) = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    companion object {
        const val MODULE_NAME = "KRAudioModule"
        private var recorder: MediaRecorder? = null
        private var recordFile: File? = null
        private var recordStartedAt = 0L
        private var interrupted = false
        private var player: MediaPlayer? = null
        private var prepared = false
        private var ended = false

        private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
            if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                if (recorder != null) interrupted = true
                player?.let { if (prepared && it.isPlaying) it.pause() }
            }
        }
    }
}
