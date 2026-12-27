#import <UIKit/UIKit.h>

/// 共享层 Accessibility.kt 的 hiddenFromReader：读屏跳过这个视图和里面的所有内容。
/// Kuikly 按 `setCss_属性名:` 找方法，"1" 跳过，"0" 恢复，视图被复用时传 nil
@interface UIView (KRA11yHidden)
- (void)setCss_a11yHidden:(NSString *)value;
@end

@implementation UIView (KRA11yHidden)
- (void)setCss_a11yHidden:(NSString *)value { self.accessibilityElementsHidden = [value isEqual:@"1"]; }
@end
