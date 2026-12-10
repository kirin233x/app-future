#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

/// 每个 Kuikly 页面都要带的全局配置（接口地址、大模型配置、机型）。
/// 共享层 BasePage 用它初始化 AppGraph，key 与 Android / 鸿蒙一致。
@interface AppPageData : NSObject
+ (NSDictionary *)withGlobalConfig:(nullable NSDictionary *)pageData;
@end

NS_ASSUME_NONNULL_END
