#include "napi/native_api.h"
// Kotlin/Native 生成的 C 头文件（./ohosApp/build_shared.sh 从 shared/build/bin/ohosArm64/debugShared 拷贝过来）
#include "libshared_api.h"
#include "host_bridge.h"
#include "image_decode.h"

// 初始化 Kuikly 的 Kotlin 运行时，返回 handler 给 KuiklyNativeManager
static napi_value InitKuikly(napi_env env, napi_callback_info info) {
    RegisterImageDecode();
    // initKuikly() 由 Kuikly KSP 在 shared 模块里生成；symbols 入口名取决于 framework 名（shared）
    auto api = libshared_symbols();
    int handler = api->kotlin.root.initKuikly();
    napi_value result;
    napi_create_int32(env, handler, &result);
    return result;
}

EXTERN_C_START
static napi_value Init(napi_env env, napi_value exports) {
    napi_property_descriptor desc[] = {
        {"initKuikly", nullptr, InitKuikly, nullptr, nullptr, nullptr, napi_default, nullptr},
    };
    napi_define_properties(env, exports, sizeof(desc) / sizeof(desc[0]), desc);
    // 宿主通道：原生页面调用共享逻辑（host_bridge.cpp）
    RegisterHostBridge(env, exports);
    return exports;
}
EXTERN_C_END

static napi_module entryModule = {
    .nm_version = 1,
    .nm_flags = 0,
    .nm_filename = nullptr,
    .nm_register_func = Init,
    .nm_modname = "entry",
    .nm_priv = ((void *)0),
    .reserved = {0},
};

extern "C" __attribute__((constructor)) void RegisterEntryModule(void) {
    napi_module_register(&entryModule);
}
