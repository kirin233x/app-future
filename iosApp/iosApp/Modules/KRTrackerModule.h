#import <Foundation/Foundation.h>
#import <OpenKuiklyIOSRender/KRBaseModule.h>

NS_ASSUME_NONNULL_BEGIN

/// 埋点出口：接入统计 SDK 时实现该协议，在 AppDelegate 里 `KRTrackerModule.adapter = [XxxAdapter new]`
@protocol KRTrackerAdapter <NSObject>
- (void)track:(NSString *)name type:(NSString *)type params:(NSDictionary *)params time:(long long)timeMillis;
@optional
- (void)setUserId:(nullable NSString *)userId;
- (void)setCommonParams:(NSDictionary *)params;
- (void)flush;
@end

/// 崩溃 SDK 出口。Bugly / Sentry 自己会抓原生崩溃；共享层捕获的问题（协程、Kuikly 页面、手动上报）经这里转给它：
/// `KRTrackerModule.crashAdapter = [XxxCrashAdapter new]`。用户同意隐私协议之后才会调用；内容已脱敏，userId 是哈希
@protocol KRCrashAdapter <NSObject>
- (void)report:(NSString *)kind type:(NSString *)type message:(NSString *)message stack:(NSString *)stack context:(NSDictionary *)context;
@optional
- (void)setCrashUserId:(nullable NSString *)hashedUserId;
@end

/// 类名必须等于共享层 TrackerModule.MODULE_NAME（"KRTrackerModule"）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）
@interface KRTrackerModule : KRBaseModule
@property (class, nonatomic, strong) id<KRTrackerAdapter> adapter;
@property (class, nonatomic, strong, nullable) id<KRCrashAdapter> crashAdapter;
@end

NS_ASSUME_NONNULL_END
