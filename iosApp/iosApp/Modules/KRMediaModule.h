#import <UIKit/UIKit.h>
#import <OpenKuiklyIOSRender/KRBaseModule.h>

NS_ASSUME_NONNULL_BEGIN

/// 选图 / 拍照（PHPickerViewController / UIImagePickerController）、直接读相册（KRAlbumReader）。类名 = 共享层 NativeModuleNames.MEDIA。
/// 协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）
@interface KRMediaModule : KRBaseModule
/// 缩放到长边 ≤ maxSide、按方向摆正、JPEG 写到 Caches/picked（共享层 CacheDirs.PICKED，自动清理和空间统计都按它找）。写不进去返回 nil
+ (nullable NSDictionary *)saveImage:(UIImage *)image maxSide:(NSInteger)maxSide quality:(CGFloat)quality index:(NSInteger)index;
@end

NS_ASSUME_NONNULL_END
