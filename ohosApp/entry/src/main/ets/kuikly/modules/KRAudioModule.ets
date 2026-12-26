import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { media } from '@kit.MediaKit';
import { fileIo as fs } from '@kit.CoreFileKit';
import { fail, ModuleSupport } from './ModuleSupport';

interface AudioArgs {
  path?: string;
  source?: string;
  ms?: number;
}

interface OkResult {
  ok: boolean;
}

interface RecordStatusResult {
  ok: boolean;
  ms: number;
  db: number;
}

interface RecordResult {
  ok: boolean;
  ms: number;
  size: number;
}

interface PlayStatusResult {
  ok: boolean;
  state: string;
  ms: number;
  durationMs: number;
}

const OK: OkResult = { ok: true };

/** 正在录的一路 */
class RecordSession {
  startedAt: number = 0;
  interrupted: boolean = false;
  readonly recorder: media.AVRecorder;
  readonly file: fs.File;
  readonly path: string;

  constructor(recorder: media.AVRecorder, file: fs.File, path: string) {
    this.recorder = recorder;
    this.file = file;
    this.path = path;
  }

  async close(): Promise<void> {
    await this.recorder.release();
    fs.closeSync(this.file);
  }
}

/** 正在播的一路。[file] 只有播放本地文件时才有 */
class PlaySession {
  failed: string = '';
  readonly player: media.AVPlayer;
  readonly file: fs.File | null;

  constructor(player: media.AVPlayer, file: fs.File | null) {
    this.player = player;
    this.file = file;
  }

  async close(): Promise<void> {
    await this.player.release();
    if (this.file) {
      fs.closeSync(this.file);
    }
  }
}

/**
 * 录音与播放 Module（异步单次）。协议见 docs/modules/bridge.md。
 * 录音和播放都是进程级一份：开始和停止可能来自不同页面的 Module 实例。音频焦点由系统管理。
 */
export class KRAudioModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRAudioModule';
  private static record: RecordSession | null = null;
  private static play: PlaySession | null = null;

  syncMode(): boolean {
    return false;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    this.handle(method, ModuleSupport.parse<AudioArgs>(params))
      .then((r: Object) => ModuleSupport.reply(callback, r))
      .catch((e: Error) => ModuleSupport.reply(callback, fail('failed', e.message ?? '音频操作失败')));
    return null;
  }

  private async handle(method: string, a: AudioArgs): Promise<Object> {
    const player = KRAudioModule.play?.player;
    switch (method) {
      case 'recordStart':
        return this.recordStart(a.path ?? '');
      case 'recordStatus':
        return this.recordStatus();
      case 'recordStop':
        return this.recordStop();
      case 'recordCancel':
        await this.recordCancel();
        return OK;
      case 'playStart':
        return this.playStart(a.source ?? '');
      case 'playStatus':
        return this.playStatus();
      case 'playPause':
        await player?.pause();
        return OK;
      case 'playResume':
        await player?.play();
        return OK;
      case 'playSeek':
        player?.seek(a.ms ?? 0);
        return OK;
      case 'playStop':
        await this.playStop();
        return OK;
      default:
        return fail('unsupported', method);
    }
  }

  private async recordStart(path: string): Promise<Object> {
    await this.recordCancel();
    const dir = path.substring(0, path.lastIndexOf('/'));
    if (!fs.accessSync(dir)) {
      fs.mkdirSync(dir, true);
    }
    const session = new RecordSession(await media.createAVRecorder(), fs.openSync(path, fs.OpenMode.CREATE | fs.OpenMode.READ_WRITE), path);
    try {
      // 来电等情况系统会自己暂停录音
      session.recorder.on('stateChange', (state: media.AVRecorderState) => {
        if (state === 'paused' || state === 'error') {
          session.interrupted = true;
        }
      });
      session.recorder.on('error', () => {
        session.interrupted = true;
      });
      const profile: media.AVRecorderProfile = {
        audioBitrate: 64000, audioChannels: 1, audioCodec: media.CodecMimeType.AUDIO_AAC, audioSampleRate: 44100,
        fileFormat: media.ContainerFormatType.CFT_MPEG_4A,
      };
      const config: media.AVRecorderConfig = {
        audioSourceType: media.AudioSourceType.AUDIO_SOURCE_TYPE_MIC, profile: profile, url: `fd://${session.file.fd}`,
      };
      await session.recorder.prepare(config);
      await session.recorder.start();
    } catch (e) {
      await session.close();
      fs.unlinkSync(path);
      throw e as Error;
    }
    session.startedAt = Date.now();
    KRAudioModule.record = session;
    return OK;
  }

  private async recordStatus(): Promise<Object> {
    const session = KRAudioModule.record;
    if (!session || session.interrupted) {
      return fail('interrupted', '录音中断了');
    }
    const amplitude = await session.recorder.getAudioCapturerMaxAmplitude();
    const r: RecordStatusResult = { ok: true, ms: Date.now() - session.startedAt, db: 20 * Math.log10(Math.max(amplitude, 1) / 32767) };
    return r;
  }

  private async recordStop(): Promise<Object> {
    const session = KRAudioModule.record;
    if (!session) {
      return fail('idle', '没有在录音');
    }
    KRAudioModule.record = null;
    const ms = Date.now() - session.startedAt;
    try {
      await session.recorder.stop();
    } finally {
      await session.close();
    }
    const r: RecordResult = { ok: true, ms: ms, size: fs.statSync(session.path).size };
    return r;
  }

  private async recordCancel(): Promise<void> {
    const session = KRAudioModule.record;
    if (!session) {
      return;
    }
    KRAudioModule.record = null;
    await session.close();
    fs.unlinkSync(session.path);
  }

  private async playStart(source: string): Promise<Object> {
    await this.playStop();
    const player = await media.createAVPlayer();
    const file = source.startsWith('http') ? null : fs.openSync(source, fs.OpenMode.READ_ONLY);
    const session = new PlaySession(player, file);
    KRAudioModule.play = session;
    return new Promise<Object>((resolve) => {
      player.on('error', (e: Error) => {
        session.failed = e.message ?? '无法播放';
        resolve(fail('failed', session.failed));
      });
      player.on('stateChange', (state: string) => {
        if (state === 'initialized') {
          player.prepare().catch(() => {});
        } else if (state === 'prepared') {
          player.play().catch(() => {});
        } else if (state === 'playing' || state === 'released') {
          resolve(OK);
        }
      });
      player.url = file ? `fd://${file.fd}` : source;
    });
  }

  private playStatus(): Object {
    const session = KRAudioModule.play;
    if (!session || session.failed.length > 0) {
      return fail('idle', session?.failed ?? '没有在播放');
    }
    const p = session.player;
    const state = p.state === 'completed' ? 'ended' : (p.state === 'paused' ? 'paused' : 'playing');
    const r: PlayStatusResult = { ok: true, state: state, ms: Math.max(p.currentTime, 0), durationMs: Math.max(p.duration, 0) };
    return r;
  }

  private async playStop(): Promise<void> {
    const session = KRAudioModule.play;
    KRAudioModule.play = null;
    await session?.close();
  }
}
