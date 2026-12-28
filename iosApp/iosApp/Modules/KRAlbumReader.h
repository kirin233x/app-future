#import <Foundation/Foundation.h>
#import <OpenKuiklyIOSRender/KRBaseModule.h>

NS_ASSUME_NONNULL_BEGIN

/// 直接读系统相册（KRMediaModule 的 albums / albumItems / exportItem / chooseMore），给 App 自己的选择页用。协议见 docs/modules/bridge.md。
/// 缩略图地址是 `ph://<localIdentifier>`，由 KRImageHandler 加载
@interface KRAlbumReader : NSObject
+ (void)albums:(NSDictionary *)args callback:(KuiklyRenderCallback _Nullable)callback;
+ (void)items:(NSDictionary *)args callback:(KuiklyRenderCallback _Nullable)callback;
+ (void)exportItem:(NSDictionary *)args callback:(KuiklyRenderCallback _Nullable)callback;
+ (void)chooseMore:(KuiklyRenderCallback _Nullable)callback;
@end

NS_ASSUME_NONNULL_END
