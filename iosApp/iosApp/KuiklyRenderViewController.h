#import <UIKit/UIKit.h>

NS_ASSUME_NONNULL_BEGIN

/// Kuikly 页面容器（对应 Android 的 KuiklyRenderActivity）
@interface KuiklyRenderViewController : UIViewController

/// @param pageName Kotlin 侧 @Page("xxx") 的名字
/// @param pageData 页面参数，Kotlin 侧通过 pageData.params 读取
- (instancetype)initWithPageName:(NSString *)pageName pageData:(nullable NSDictionary *)pageData;

@end

NS_ASSUME_NONNULL_END
