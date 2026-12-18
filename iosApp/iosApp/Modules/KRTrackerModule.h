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

/// 类名必须等于共享层 TrackerModule.MODULE_NAME（"KRTrackerModule"）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）
@interface KRTrackerModule : KRBaseModule
@property (class, nonatomic, strong) id<KRTrackerAdapter> adapter;
@end

NS_ASSUME_NONNULL_END
