#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

/// 系统状态订阅（KRSystemModule.observe）：网络、深色、语言、字号。进程内只有共享层一个订阅者，重复订阅会替换前一个。
/// 只推送变化的字段，首次推送全部；一律主线程回调。
@interface KRSystemObserver : NSObject
+ (void)start:(void (^)(NSDictionary *state))onChange;
+ (void)stop;
/// 启动配置用的当前值：dark("1"/"0")、language(BCP-47)、fontScale
+ (NSDictionary<NSString *, NSString *> *)configState;
@end

NS_ASSUME_NONNULL_END
