#import <Foundation/Foundation.h>
#import <OpenKuiklyIOSRender/KRBaseModule.h>

NS_ASSUME_NONNULL_BEGIN

/// 扫码 Module。类名必须等于共享层 NativeModuleNames 里的 "KRScanModule"。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）
@interface KRScanModule : KRBaseModule
@end

NS_ASSUME_NONNULL_END
