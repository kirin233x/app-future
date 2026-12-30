#import <UIKit/UIKit.h>
#import <OpenKuiklyIOSRender/KuiklyRenderViewExportProtocol.h>

NS_ASSUME_NONNULL_BEGIN

/// Lottie 动画（共享层 AppLottie 的 iOS 落地）。类名必须等于共享层 viewName()。协议见 docs/modules/native-view.md
@interface KRLottieView : UIView <KuiklyRenderViewExportProtocol>
@end

NS_ASSUME_NONNULL_END
