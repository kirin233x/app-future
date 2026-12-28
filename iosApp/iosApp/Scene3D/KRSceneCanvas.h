#import <UIKit/UIKit.h>

NS_ASSUME_NONNULL_BEGIN

/// 把共享层的 SceneTexture 画成一张图。算法三端一致，见 docs/modules/scene3d.md。在后台线程调用
@interface KRSceneCanvas : NSObject
/// 返回 RGBA 像素，从左上角开始，边长写进 size
- (nullable NSData *)draw:(NSDictionary *)texture size:(uint32_t *)size;
/// #RRGGBB → 颜色，写错时为黑色
+ (UIColor *)color:(NSString *)hex;
@end

NS_ASSUME_NONNULL_END
