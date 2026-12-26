#import <UIKit/UIKit.h>
#import <OpenKuiklyIOSRender/KRBaseModule.h>

NS_ASSUME_NONNULL_BEGIN

/// 微信、微博、抖音、小红书等分享 SDK 的接入点，写好后用 [KRShareModule addAdapter:] 登记（docs/modules/share.md）。
/// SDK 的初始化写在 KRSystemModule 的 initSdk，由启动任务决定时机
@protocol KRShareAdapter <NSObject>
/// 能分享的渠道 id（见共享层 ShareChannel），没装对应 App 时不要返回
- (NSArray<NSString *> *)channels;
/// 参数同 bridge.md 的 share；image 是网络图片时要自己下载并压到 SDK 要求的大小。
/// 分享完调 done：nil 表示成功，否则是 cancelled / failed。SDK 不告诉结果时按成功算，要保证一定会调
- (void)share:(NSString *)channel content:(NSDictionary *)content from:(UIViewController *)controller done:(void (^)(NSString * _Nullable code))done;
@end

/// 分享 Module（异步单次）。类名必须等于共享层 NativeModuleNames 里的 "KRShareModule"。协议见 docs/modules/bridge.md
@interface KRShareModule : KRBaseModule
+ (void)addAdapter:(id<KRShareAdapter>)adapter;
@end

NS_ASSUME_NONNULL_END
