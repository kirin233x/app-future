#import <Foundation/Foundation.h>
#import <OpenKuiklyIOSRender/KRBaseModule.h>

NS_ASSUME_NONNULL_BEGIN

/// 选视频 / 拍视频（KRMediaModule.pickVideos）。协议见 docs/modules/bridge.md
@interface KRVideoPicker : NSObject
+ (void)pick:(NSDictionary *)args callback:(KuiklyRenderCallback _Nullable)callback;
@end

NS_ASSUME_NONNULL_END
