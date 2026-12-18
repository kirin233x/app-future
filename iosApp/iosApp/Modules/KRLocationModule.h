#import <Foundation/Foundation.h>
#import <OpenKuiklyIOSRender/KRBaseModule.h>

NS_ASSUME_NONNULL_BEGIN

/// 类名必须等于共享层 LocationModule.MODULE_NAME（"KRLocationModule"），iOS 按类名自动发现 Module。
/// 协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）
@interface KRLocationModule : KRBaseModule
@end

NS_ASSUME_NONNULL_END
