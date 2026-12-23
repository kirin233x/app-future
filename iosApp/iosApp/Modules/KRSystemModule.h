#import <UIKit/UIKit.h>
#import <Foundation/Foundation.h>
#import <OpenKuiklyIOSRender/KRBaseModule.h>

NS_ASSUME_NONNULL_BEGIN

/// 类名必须等于共享层 SystemModule.MODULE_NAME（"KRSystemModule"）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）
@interface KRSystemModule : KRBaseModule
/// 当前状态栏是否深色文字（KuiklyRenderViewController.preferredStatusBarStyle 读取）
@property (class, nonatomic, readonly) BOOL statusBarDarkContent;
/// 页面要求的方向；0 = 没有要求，用默认策略（AppDelegate 读取）
@property (class, nonatomic, readonly) UIInterfaceOrientationMask lockedOrientations;
/// 当前最上层的 ViewController（弹系统界面用：选图、分享、生物识别）
+ (UIViewController *)topController;
@end

NS_ASSUME_NONNULL_END
