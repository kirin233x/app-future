import { KRRecord } from '@kuikly-open/render';
import { util } from '@kit.ArkTS';
import { deviceInfo } from '@kit.BasicServicesKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { resourceManager } from '@kit.LocalizationKit';

/**
 * 每个 Kuikly 页面都要带的全局配置（接口地址、大模型配置、机型、深色模式），共享层 BasePage / AppPage 用它初始化。
 * 配置来自 resources/rawfile/app_config.json（本地文件，已 gitignore；参考 app_config.example.json）。
 * key 与 Android local.properties / iOS AppConfig.plist 一致。
 */
let cachedConfig: Record<string, string> | null = null;

function loadAppConfig(context: Context): Record<string, string> {
  if (cachedConfig) {
    return cachedConfig;
  }
  let conf: Record<string, string> = {};
  try {
    const bytes = context.resourceManager.getRawFileContentSync('app_config.json');
    const text = util.TextDecoder.create('utf-8').decodeToString(bytes);
    conf = JSON.parse(text) as Record<string, string>;
  } catch (e) {
    hilog.info(0x30, 'CarAI', '%{public}s', 'no app_config.json: mock api, offline AI only');
  }
  cachedConfig = conf;
  return conf;
}

export function withGlobalConfig(context: Context, pageData: KRRecord | null): KRRecord {
  const data: KRRecord = {};
  const conf = loadAppConfig(context);
  Object.keys(conf).forEach((k) => {
    data[k] = String(conf[k]);
  });
  if (pageData) {
    Object.keys(pageData).forEach((k) => {
      data[k] = pageData[k];
    });
  }
  data['deviceModel'] = `${deviceInfo.manufacture} ${deviceInfo.productModel}`;
  // 系统深色模式（共享层 ThemeManager「跟随系统」用）
  data['isDarkMode'] = context.resourceManager.getConfigurationSync().colorMode === resourceManager.ColorMode.DARK ? '1' : '0';
  return data;
}
