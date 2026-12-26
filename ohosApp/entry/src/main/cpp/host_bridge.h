#pragma once
#include "napi/native_api.h"

// 注册宿主通道相关的 N-API 方法（hostStart / hostLaunch / hostCallback / apiCall / apiSubscribe / apiCancel）
void RegisterHostBridge(napi_env env, napi_value exports);
