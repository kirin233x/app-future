#import <UIKit/UIKit.h>
#import <OpenKuiklyIOSRender/KuiklyRenderViewExportProtocol.h>

NS_ASSUME_NONNULL_BEGIN

/// 3D 模型（共享层 Scene3D 的 iOS 落地）。类名必须等于共享层 viewName()。协议见 docs/modules/scene3d.md
@interface KRScene3DView : UIView <KuiklyRenderViewExportProtocol, UIGestureRecognizerDelegate>
@end

NS_ASSUME_NONNULL_END
