import { KRRecord } from '@kuikly-open/render';
import { process, util } from '@kit.ArkTS';
import { deviceInfo, systemDateTime } from '@kit.BasicServicesKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { bundleManager } from '@kit.AbilityKit';
import { display } from '@kit.ArkUI';
import { SystemObserver } from './SystemObserver';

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
  if (pageData) {
    Object.keys(pageData).forEach((k) => {
      data[k] = pageData[k];
    });
  }
  // 全局配置优先：页面参数可能来自外部链接，不能改接口地址等配置
  Object.keys(conf).forEach((k) => {
    data[k] = String(conf[k]);
  });
  // 不传的话共享层按调试包处理：正式包也能切环境、跳过证书校验
  data['debug'] = String(context.applicationInfo.debug);
  data['deviceModel'] = `${deviceInfo.manufacture} ${deviceInfo.productModel}`;
  data['brand'] = deviceInfo.brand;
  data['channel'] = 'appgallery';
  try {
    data['versionCode'] = String(bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_DEFAULT).versionCode);
  } catch (e) {
    data['versionCode'] = '0';
  }
  // 系统深色 / 语言 / 字号的初始值；之后的变化由 KRSystemModule.observe 推送
  const system = SystemObserver.configState();
  data['isDarkMode'] = system.dark ?? '0';
  data['language'] = system.language ?? '';
  data['fontScale'] = system.fontScale ?? '1';
  return data;
}

/**
 * 共享层运行时的启动配置（EntryAbility → AppHost.start）：与 pageData 同一套键，再加平台 / 系统 / App 版本 / 屏幕尺寸。
 */
export function runtimeConfig(context: Context): Record<string, string> {
  const conf: Record<string, string> = {};
  const data = withGlobalConfig(context, null);
  Object.keys(data).forEach((k) => {
    conf[k] = String(data[k]);
  });
  conf['platform'] = 'ohos';
  // 进程启动的时刻，用来统计冷启动耗时
  conf['processStartMs'] = String(Date.now() - (systemDateTime.getUptime(systemDateTime.TimeType.STARTUP) - process.getStartRealtime()));
  conf['osVersion'] = deviceInfo.osFullName;
  try {
    conf['appVersion'] = bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_DEFAULT).versionName;
  } catch (e) {
    conf['appVersion'] = '';
  }
  try {
    const d = display.getDefaultDisplaySync();
    conf['screenWidth'] = String(Math.round(d.width / d.densityPixels));
    conf['screenHeight'] = String(Math.round(d.height / d.densityPixels));
  } catch (e) {
    hilog.info(0x30, 'CarAI', '%{public}s', 'display info unavailable');
  }
  return conf;
}
