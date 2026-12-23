#import <UIKit/UIKit.h>

NS_ASSUME_NONNULL_BEGIN

/// 调试包：显示上次运行的崩溃堆栈，可复制
@interface KRCrashPage : UIViewController
+ (void)presentWithText:(NSString *)text;
@end

NS_ASSUME_NONNULL_END
