#import <Foundation/Foundation.h>
#import <OpenKuiklyIOSRender/KRBaseModule.h>

NS_ASSUME_NONNULL_BEGIN

/// 选视频 / 拍视频（KRMediaModule.pickVideos）。协议见 docs/modules/bridge.md
@interface KRVideoPicker : NSObject
+ (void)pick:(NSDictionary *)args callback:(KuiklyRenderCallback _Nullable)callback;
/// 复制到 Caches/picked（共享层 CacheDirs.PICKED，自动清理和空间统计都按它找）并取第一帧做封面，不压缩。
/// 读取失败返回 nil，超过 maxBytes 返回 @{@"tooLarge": @YES}
+ (nullable NSDictionary *)saveVideo:(NSURL *)source maxBytes:(unsigned long long)maxBytes index:(NSUInteger)index;
@end

NS_ASSUME_NONNULL_END
