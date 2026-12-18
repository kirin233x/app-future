#import <Foundation/Foundation.h>
#import <shared/shared.h>

NS_ASSUME_NONNULL_BEGIN

/// 宿主通道（共享层 shared-umbrella 的 NativeHost 协议）：共享层不经 Kuikly 直接调用原生 Module。
/// 按模块名反射创建同名 KR*Module（与 Kuikly 页面用的是同一批类），调用 `- (id)method:(NSDictionary *)args`。
/// AppDelegate 启动时传给 `[SharedAppHost.shared startHost:config:]`。
@interface KRNativeHost : NSObject <SharedNativeHost>
+ (instancetype)shared;
@end

/// 原生页面调用共享逻辑的小工具（JSON ↔ NSDictionary）。接口清单：docs/modules/native-api.md
@interface KRAppApi : NSObject
/// 调用共享逻辑接口；回调在主线程，result = {ok, data} 或 {ok:false, code, message}
+ (void)call:(NSString *)api params:(nullable NSDictionary *)params completion:(void (^)(NSDictionary *result))completion;
/// 订阅状态（立即推送当前值），返回订阅 ID，页面销毁时调用 cancel:
+ (int32_t)subscribe:(NSString *)topic handler:(void (^)(NSDictionary *result))handler;
+ (void)cancel:(int32_t)subscriptionId;
@end

NS_ASSUME_NONNULL_END
