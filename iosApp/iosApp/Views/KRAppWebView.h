#import <UIKit/UIKit.h>
#import <OpenKuiklyIOSRender/KuiklyRenderViewExportProtocol.h>

NS_ASSUME_NONNULL_BEGIN

/// 内嵌网页（共享层 AppWebView 的 iOS 落地）。类名必须等于共享层 viewName()。协议见 docs/modules/native-view.md
@interface KRAppWebView : UIView <KuiklyRenderViewExportProtocol>
@end

NS_ASSUME_NONNULL_END
