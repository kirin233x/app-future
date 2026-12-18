#import <UIKit/UIKit.h>

NS_ASSUME_NONNULL_BEGIN

/// 原生页面 + 共享逻辑示例（页面名 native/profile，其它 native/xxx 也落到这里）。
/// 通过 KRAppApi（→ SharedAppHost）调用共享层：登录态、环境、主题、埋点、路由与 Kuikly 页面是同一份。
@interface NativeDemoViewController : UIViewController
- (instancetype)initWithName:(NSString *)name params:(NSDictionary *)params;
@end

NS_ASSUME_NONNULL_END
