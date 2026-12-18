#import <UIKit/UIKit.h>

NS_ASSUME_NONNULL_BEGIN

/// 原生页面示例：Kuikly 里 Router.openNative("demo") 打开（页面名 native/demo）
@interface NativeDemoViewController : UIViewController
- (instancetype)initWithName:(NSString *)name params:(NSDictionary *)params;
@end

NS_ASSUME_NONNULL_END
