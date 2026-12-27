import { accessibility } from '@kit.AccessibilityKit';
import { AbilityConstant, Configuration, ConfigurationConstant } from '@kit.AbilityKit';
import { i18n } from '@kit.LocalizationKit';
import { connection } from '@kit.NetworkKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { AppGlobal } from './AppGlobal';

/** 推送给共享层的系统状态，只带变化的字段。dark: "1" / "0"，language: BCP-47 */
export interface SystemState {
  event?: string;
  network?: string;
  dark?: string;
  language?: string;
  fontScale?: string;
  screenReader?: string;
  foreground?: string;
  memory?: string;
}

type Listener = (state: SystemState) => void;

/**
 * 系统状态订阅（KRSystemModule.observe）：网络、深色、语言、字号、读屏。进程内只有共享层一个订阅者，重复订阅会替换前一个。
 * 只推送变化的字段，首次推送全部。只在 UI 主线程使用。
 */
export class SystemObserver {
  private static listener: Listener | null = null;
  private static last: SystemState = {};
  private static netConnection: connection.NetConnection | null = null;
  private static accessibilityRegistered: boolean = false;
  private static latest: Configuration | null = null;

  static start(listener: Listener): void {
    SystemObserver.listener = listener;
    SystemObserver.last = {};
    SystemObserver.registerNetwork();
    SystemObserver.registerAccessibility();
    const state = SystemObserver.configState();
    state.network = SystemObserver.networkType();
    state.screenReader = SystemObserver.screenReader();
    SystemObserver.push(state);
  }

  static stop(): void {
    SystemObserver.listener = null;
  }

  /** EntryAbility.onConfigurationUpdate 转发 */
  static onConfiguration(config: Configuration): void {
    SystemObserver.latest = config;
    SystemObserver.push(SystemObserver.configState());
  }

  /** EntryAbility.onForeground / onBackground 转发 */
  static onForeground(on: boolean): void {
    const state: SystemState = { foreground: on ? '1' : '0' };
    SystemObserver.push(state);
  }

  /** EntryAbility.onMemoryLevel 转发。是事件不是状态，不经过 push 的去重；MODERATE 还不紧张，忽略 */
  static onMemoryLevel(level: AbilityConstant.MemoryLevel): void {
    if (level === AbilityConstant.MemoryLevel.MEMORY_LEVEL_MODERATE) {
      return;
    }
    const memory = level === AbilityConstant.MemoryLevel.MEMORY_LEVEL_CRITICAL ? 'critical' : 'low';
    const state: SystemState = { event: 'progress', memory: memory };
    SystemObserver.listener?.(state);
  }

  static configState(): SystemState {
    const config = SystemObserver.latest ?? AppGlobal.context?.config;
    const state: SystemState = {
      dark: config?.colorMode === ConfigurationConstant.ColorMode.COLOR_MODE_DARK ? '1' : '0',
      language: i18n.System.getSystemLanguage(),
      fontScale: String(config?.fontSizeScale ?? 1),
    };
    return state;
  }

  static networkType(): string {
    try {
      const net = connection.getDefaultNetSync();
      if (!net || net.netId === 0) {
        return 'none';
      }
      const types = connection.getNetCapabilitiesSync(net).bearerTypes;
      if (types.includes(connection.NetBearType.BEARER_WIFI)) {
        return 'wifi';
      }
      if (types.includes(connection.NetBearType.BEARER_CELLULAR)) {
        return 'cellular';
      }
      if (types.includes(connection.NetBearType.BEARER_ETHERNET)) {
        return 'ethernet';
      }
      return 'unknown';
    } catch (e) {
      return 'unknown';
    }
  }

  /** 用「触摸浏览」判断读屏是否打开。isScreenReaderOpenSync 要 API 18，这里最低支持 12 */
  static screenReader(): string {
    try {
      return accessibility.isOpenTouchGuideSync() ? '1' : '0';
    } catch (e) {
      return '0';
    }
  }

  private static registerAccessibility(): void {
    if (SystemObserver.accessibilityRegistered) {
      return;
    }
    try {
      accessibility.on('touchGuideStateChange', (on: boolean) => {
        const state: SystemState = { screenReader: on ? '1' : '0' };
        SystemObserver.push(state);
      });
      SystemObserver.accessibilityRegistered = true;
    } catch (e) {
      hilog.warn(0x30, 'CarAI', '%{public}s', 'accessibility observer unavailable');
    }
  }

  private static registerNetwork(): void {
    if (SystemObserver.netConnection) {
      return;
    }
    // 事件只当作「网络变了」的信号，再查一次默认网络：WiFi 断开时可能已经切到蜂窝，不能直接当成断网
    const refresh = () => {
      const state: SystemState = { network: SystemObserver.networkType() };
      SystemObserver.push(state);
    };
    try {
      const net = connection.createNetConnection();
      net.on('netCapabilitiesChange', refresh);
      net.on('netLost', refresh);
      net.on('netUnavailable', refresh);
      net.register((e) => {
        if (e) {
          hilog.warn(0x30, 'CarAI', 'net register failed %{public}d', e.code);
        }
      });
      SystemObserver.netConnection = net;
    } catch (e) {
      hilog.warn(0x30, 'CarAI', '%{public}s', 'net observer unavailable');
    }
  }

  private static push(state: SystemState): void {
    const listener = SystemObserver.listener;
    if (!listener) {
      return;
    }
    const last = SystemObserver.last;
    const changed: SystemState = {};
    let dirty = false;
    if (state.network !== undefined && state.network !== last.network) {
      changed.network = last.network = state.network;
      dirty = true;
    }
    if (state.dark !== undefined && state.dark !== last.dark) {
      changed.dark = last.dark = state.dark;
      dirty = true;
    }
    if (state.language !== undefined && state.language !== last.language) {
      changed.language = last.language = state.language;
      dirty = true;
    }
    if (state.fontScale !== undefined && state.fontScale !== last.fontScale) {
      changed.fontScale = last.fontScale = state.fontScale;
      dirty = true;
    }
    if (state.screenReader !== undefined && state.screenReader !== last.screenReader) {
      changed.screenReader = last.screenReader = state.screenReader;
      dirty = true;
    }
    if (state.foreground !== undefined && state.foreground !== last.foreground) {
      changed.foreground = last.foreground = state.foreground;
      dirty = true;
    }
    if (dirty) {
      // 宿主通道收到 progress 以外的事件会当成结束并释放回调
      changed.event = 'progress';
      listener(changed);
    }
  }
}
