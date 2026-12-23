#import <Foundation/Foundation.h>
#import <OpenKuiklyIOSRender/KRBaseModule.h>

NS_ASSUME_NONNULL_BEGIN

/// 通知与推送 Module（UserNotifications + APNs）。类名必须等于共享层 NativeModuleNames 里的 "KRPushModule"。协议见 docs/modules/bridge.md
/// 要收远程推送，需在 Xcode 的 Signing & Capabilities 里加 Push Notifications；推送内容里用 "link" 字段带跳转链接
@interface KRPushModule : KRBaseModule
/// 启动时调用（必须在 didFinishLaunching 返回之前）：接管前台展示与通知点击
+ (void)install;
/// AppDelegate 收到系统回调后转发
+ (void)didRegisterWithDeviceToken:(NSData *)deviceToken;
+ (void)didFailToRegister:(NSError *)error;
@end

NS_ASSUME_NONNULL_END
