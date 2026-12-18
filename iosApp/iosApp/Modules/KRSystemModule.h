#import <Foundation/Foundation.h>
#import <OpenKuiklyIOSRender/KRBaseModule.h>

NS_ASSUME_NONNULL_BEGIN

/// 类名必须等于共享层 SystemModule.MODULE_NAME（"KRSystemModule"）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）
@interface KRSystemModule : KRBaseModule
/// 当前状态栏是否深色文字（KuiklyRenderViewController.preferredStatusBarStyle 读取）
@property (class, nonatomic, readonly) BOOL statusBarDarkContent;
@end

NS_ASSUME_NONNULL_END
