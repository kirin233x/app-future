#import "KRNativeHost.h"
#import "KRModuleSupport.h"
#import <OpenKuiklyIOSRender/KRBaseModule.h>

/// Module 返回值 / 回调数据统一转成字符串（与 Kuikly 通道一致）
static NSString *KRResultString(id result) {
    if (!result || result == [NSNull null]) return @"";
    if ([result isKindOfClass:[NSString class]]) return result;
    if ([result isKindOfClass:[NSDictionary class]] || [result isKindOfClass:[NSArray class]]) return KRJSONString(result);
    return [result description];
}

static NSDictionary *KRParseJSON(NSString *json) {
    if (json.length == 0) return @{};
    id obj = [NSJSONSerialization JSONObjectWithData:[json dataUsingEncoding:NSUTF8StringEncoding] options:0 error:nil];
    return [obj isKindOfClass:[NSDictionary class]] ? obj : @{};
}

@implementation KRNativeHost {
    NSMutableDictionary<NSString *, id> *_modules;
}

+ (instancetype)shared {
    static KRNativeHost *host;
    static dispatch_once_t once;
    dispatch_once(&once, ^{ host = [KRNativeHost new]; });
    return host;
}

- (instancetype)init {
    if (self = [super init]) _modules = [NSMutableDictionary dictionary];
    return self;
}

- (nullable id)moduleNamed:(NSString *)name {
    @synchronized (self) {
        id m = _modules[name];
        if (!m) {
            Class cls = NSClassFromString(name);
            if (!cls) return nil;
            m = [cls new];
            _modules[name] = m;
        }
        return m;
    }
}

- (NSString *)callModule:(NSString *)module method:(NSString *)method params:(NSString *)params callback:(void (^ _Nullable)(NSString *))callback {
    id instance = [self moduleNamed:module];
    SEL sel = NSSelectorFromString([method stringByAppendingString:@":"]);
    if (!instance || ![instance respondsToSelector:sel]) {
        NSLog(@"[CarAI] KRNativeHost: %@.%@ 不存在", module, method);
        return @"";
    }
    NSMutableDictionary *args = [NSMutableDictionary dictionary];
    args[KR_PARAM_KEY] = params ?: @"{}";
    if (callback) {
        KuiklyRenderCallback cb = ^(id _Nullable result) { callback(KRResultString(result)); };
        args[KR_CALLBACK_KEY] = cb;
    }
#pragma clang diagnostic push
#pragma clang diagnostic ignored "-Warc-performSelector-leaks"
    id result = [instance performSelector:sel withObject:args];
#pragma clang diagnostic pop
    return KRResultString(result);
}

- (void)runOnMainTask:(void (^)(void))task {
    // 协程调度器：必须异步投递，不能就地执行
    dispatch_async(dispatch_get_main_queue(), task);
}

@end

@implementation KRAppApi

+ (void)call:(NSString *)api params:(NSDictionary *)params completion:(void (^)(NSDictionary *))completion {
    [SharedAppHost.shared callApi:api params:KRJSONString(params ?: @{}) callback:^(NSString *json) {
        completion(KRParseJSON(json));
    }];
}

+ (int32_t)subscribe:(NSString *)topic handler:(void (^)(NSDictionary *))handler {
    return [SharedAppHost.shared subscribeTopic:topic callback:^(NSString *json) {
        handler(KRParseJSON(json));
    }];
}

+ (void)cancel:(int32_t)subscriptionId {
    [SharedAppHost.shared cancelSubscriptionId:subscriptionId];
}

@end
