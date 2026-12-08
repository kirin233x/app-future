import { KRRecord } from '@kuikly-open/render';
import { util } from '@kit.ArkTS';
import { hilog } from '@kit.PerformanceAnalysisKit';

interface LlmConfigFile {
  baseUrl?: string;
  apiKey?: string;
  model?: string;
}

/**
 * 读取 resources/rawfile/llm_config.json（本地文件，已 gitignore），转成 GenUiPage 需要的 pageData。
 * 文件不存在时返回空值，页面只能用离线模式。key 与 Android / iOS 宿主一致。
 */
export function loadLlmPageData(context: Context): KRRecord {
  let conf: LlmConfigFile = {};
  try {
    const bytes = context.resourceManager.getRawFileContentSync('llm_config.json');
    const text = util.TextDecoder.create('utf-8').decodeToString(bytes);
    conf = JSON.parse(text) as LlmConfigFile;
  } catch (e) {
    hilog.info(0x30, 'KuiklyDemo', '%{public}s', 'no llm_config.json, offline only');
  }
  const data: KRRecord = {
    'llmBaseUrl': conf.baseUrl ?? '',
    'llmApiKey': conf.apiKey ?? '',
    'llmModel': conf.model ?? '',
  };
  return data;
}
