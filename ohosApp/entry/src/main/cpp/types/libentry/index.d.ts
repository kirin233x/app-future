export const initKuikly: () => number;

// 宿主通道（cpp/host_bridge.cpp），由 ets/kuikly/host/AppHost.ets 封装，页面不要直接调用
export const hostStart: (
  config: string,
  onCall: (module: string, method: string, params: string, callbackId: number) => string,
  onReply: (requestId: number, json: string) => void
) => void;
export const hostLaunch: (reason: string) => void;
export const hostCallback: (callbackId: number, data: string) => void;
export const apiCall: (api: string, params: string, requestId: number) => void;
export const apiSubscribe: (topic: string, requestId: number) => number;
export const apiCancel: (subscriptionId: number) => void;
