// 鸿蒙宿主通道：ArkTS ↔ Kotlin（libshared.so）的 C 胶水。
// Kotlin 侧：shared-umbrella/src/ohosArm64Main/kotlin/com/carai/app/host/OhosHostGlue.kt（C 函数签名三处一致）
// ArkTS 侧：ets/kuikly/host/AppHost.ets
//
// 线程：ArkTS 只能在 JS 主线程调用。Kotlin 在主线程回调时直接调 JS；在其它线程（计时器等）时经 threadsafe function 排队到主线程。
#include "host_bridge.h"
#include <hilog/log.h>
#include <cstdint>
#include <string>
#include <thread>

extern "C" {
typedef const char *(*carai_host_call_fn)(const char *module, const char *method, const char *params, int32_t callbackId);
typedef void (*carai_host_post_fn)(int32_t taskId);
typedef void (*carai_api_reply_fn)(int32_t requestId, const char *json);

// 由 Kotlin/Native 以 @CName 导出（libshared.so）
void carai_host_start(const char *config, void *callFn, void *postFn, void *replyFn);
void carai_host_launch(const char *reason);
void carai_host_callback(int32_t callbackId, const char *data);
void carai_host_run_task(int32_t taskId);
void carai_api_call(const char *api, const char *params, int32_t requestId);
int32_t carai_api_subscribe(const char *topic, int32_t requestId);
void carai_api_cancel(int32_t subscriptionId);
}

namespace {

#define LOG_TAG "CarAIHost"
#define LOGE(...) OH_LOG_Print(LOG_APP, LOG_ERROR, 0x30, LOG_TAG, __VA_ARGS__)

napi_env g_env = nullptr;
napi_ref g_onCall = nullptr;   // (module, method, params, callbackId) => string
napi_ref g_onReply = nullptr;  // (requestId, json) => void
napi_threadsafe_function g_tsfn = nullptr;
std::thread::id g_jsThread;

enum class JobType { Call, Post, Reply };

struct Job {
    JobType type;
    int32_t id = 0;
    std::string a, b, c;
};

std::string GetString(napi_env env, napi_value v) {
    size_t len = 0;
    if (napi_get_value_string_utf8(env, v, nullptr, 0, &len) != napi_ok) return "";
    std::string s(len, '\0');
    napi_get_value_string_utf8(env, v, &s[0], len + 1, &len);
    return s;
}

napi_value MakeString(napi_env env, const std::string &s) {
    napi_value v;
    napi_create_string_utf8(env, s.c_str(), s.size(), &v);
    return v;
}

napi_value MakeInt(napi_env env, int32_t i) {
    napi_value v;
    napi_create_int32(env, i, &v);
    return v;
}

// 在 JS 线程调用 ArkTS 的 onCall，返回同步结果
std::string InvokeOnCall(napi_env env, const std::string &module, const std::string &method, const std::string &params, int32_t cbId) {
    napi_value fn, undefined, result;
    if (!g_onCall || napi_get_reference_value(env, g_onCall, &fn) != napi_ok) return "";
    napi_get_undefined(env, &undefined);
    napi_value argv[4] = {MakeString(env, module), MakeString(env, method), MakeString(env, params), MakeInt(env, cbId)};
    if (napi_call_function(env, undefined, fn, 4, argv, &result) != napi_ok) return "";
    napi_valuetype t;
    napi_typeof(env, result, &t);
    return t == napi_string ? GetString(env, result) : "";
}

void InvokeOnReply(napi_env env, int32_t requestId, const std::string &json) {
    napi_value fn, undefined, result;
    if (!g_onReply || napi_get_reference_value(env, g_onReply, &fn) != napi_ok) return;
    napi_get_undefined(env, &undefined);
    napi_value argv[2] = {MakeInt(env, requestId), MakeString(env, json)};
    napi_call_function(env, undefined, fn, 2, argv, &result);
}

void CallJs(napi_env env, napi_value, void *, void *data) {
    Job *job = static_cast<Job *>(data);
    if (env) {
        switch (job->type) {
            case JobType::Call: InvokeOnCall(env, job->a, job->b, job->c, job->id); break;
            case JobType::Post: carai_host_run_task(job->id); break;
            case JobType::Reply: InvokeOnReply(env, job->id, job->a); break;
        }
    }
    delete job;
}

void Enqueue(Job *job) {
    if (!g_tsfn || napi_call_threadsafe_function(g_tsfn, job, napi_tsfn_nonblocking) != napi_ok) {
        LOGE("enqueue failed");
        delete job;
    }
}

bool OnJsThread() { return std::this_thread::get_id() == g_jsThread; }

// ---- 给 Kotlin 的 C 回调

const char *HostCall(const char *module, const char *method, const char *params, int32_t callbackId) {
    static thread_local std::string result;
    if (OnJsThread()) {
        result = InvokeOnCall(g_env, module ? module : "", method ? method : "", params ? params : "{}", callbackId);
        return result.c_str();
    }
    if (callbackId != 0) {
        Enqueue(new Job{JobType::Call, callbackId, module ? module : "", method ? method : "", params ? params : "{}"});
    } else {
        LOGE("sync call %{public}s.%{public}s off the JS thread is not supported", module, method);
    }
    result.clear();
    return result.c_str();
}

void HostPost(int32_t taskId) {
    // 协程调度器：总是排队（即使已在 JS 线程），不能就地执行
    Enqueue(new Job{JobType::Post, taskId});
}

void ApiReply(int32_t requestId, const char *json) {
    std::string s = json ? json : "{}";
    if (OnJsThread()) InvokeOnReply(g_env, requestId, s);
    else Enqueue(new Job{JobType::Reply, requestId, s});
}

// ---- N-API 方法

napi_value HostStart(napi_env env, napi_callback_info info) {
    size_t argc = 3;
    napi_value argv[3];
    napi_get_cb_info(env, info, &argc, argv, nullptr, nullptr);
    if (argc < 3 || g_env) return nullptr;
    g_env = env;
    g_jsThread = std::this_thread::get_id();
    napi_create_reference(env, argv[1], 1, &g_onCall);
    napi_create_reference(env, argv[2], 1, &g_onReply);
    napi_value name;
    napi_create_string_utf8(env, "CarAIHost", NAPI_AUTO_LENGTH, &name);
    napi_create_threadsafe_function(env, nullptr, nullptr, name, 0, 1, nullptr, nullptr, nullptr, CallJs, &g_tsfn);
    napi_unref_threadsafe_function(env, g_tsfn);
    std::string config = GetString(env, argv[0]);
    carai_host_start(config.c_str(), reinterpret_cast<void *>(&HostCall), reinterpret_cast<void *>(&HostPost),
                     reinterpret_cast<void *>(&ApiReply));
    return nullptr;
}

napi_value HostLaunch(napi_env env, napi_callback_info info) {
    size_t argc = 1;
    napi_value argv[1];
    napi_get_cb_info(env, info, &argc, argv, nullptr, nullptr);
    std::string reason = GetString(env, argv[0]);
    carai_host_launch(reason.c_str());
    return nullptr;
}

napi_value HostCallback(napi_env env, napi_callback_info info) {
    size_t argc = 2;
    napi_value argv[2];
    napi_get_cb_info(env, info, &argc, argv, nullptr, nullptr);
    int32_t id = 0;
    napi_get_value_int32(env, argv[0], &id);
    std::string data = GetString(env, argv[1]);
    carai_host_callback(id, data.c_str());
    return nullptr;
}

napi_value ApiCall(napi_env env, napi_callback_info info) {
    size_t argc = 3;
    napi_value argv[3];
    napi_get_cb_info(env, info, &argc, argv, nullptr, nullptr);
    std::string api = GetString(env, argv[0]);
    std::string params = GetString(env, argv[1]);
    int32_t requestId = 0;
    napi_get_value_int32(env, argv[2], &requestId);
    carai_api_call(api.c_str(), params.c_str(), requestId);
    return nullptr;
}

napi_value ApiSubscribe(napi_env env, napi_callback_info info) {
    size_t argc = 2;
    napi_value argv[2];
    napi_get_cb_info(env, info, &argc, argv, nullptr, nullptr);
    std::string topic = GetString(env, argv[0]);
    int32_t requestId = 0;
    napi_get_value_int32(env, argv[1], &requestId);
    return MakeInt(env, carai_api_subscribe(topic.c_str(), requestId));
}

napi_value ApiCancel(napi_env env, napi_callback_info info) {
    size_t argc = 1;
    napi_value argv[1];
    napi_get_cb_info(env, info, &argc, argv, nullptr, nullptr);
    int32_t id = 0;
    napi_get_value_int32(env, argv[0], &id);
    carai_api_cancel(id);
    return nullptr;
}

} // namespace

void RegisterHostBridge(napi_env env, napi_value exports) {
    napi_property_descriptor desc[] = {
        {"hostStart", nullptr, HostStart, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"hostLaunch", nullptr, HostLaunch, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"hostCallback", nullptr, HostCallback, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"apiCall", nullptr, ApiCall, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"apiSubscribe", nullptr, ApiSubscribe, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"apiCancel", nullptr, ApiCancel, nullptr, nullptr, nullptr, napi_default, nullptr},
    };
    napi_define_properties(env, exports, sizeof(desc) / sizeof(desc[0]), desc);
}
