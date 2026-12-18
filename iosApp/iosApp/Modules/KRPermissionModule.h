#import <Foundation/Foundation.h>
#import <OpenKuiklyIOSRender/KRBaseModule.h>

NS_ASSUME_NONNULL_BEGIN

/// 类名必须等于共享层 PermissionModule.MODULE_NAME（"KRPermissionModule"），iOS 按类名自动发现 Module。
/// 协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）
@interface KRPermissionModule : KRBaseModule
@end

NS_ASSUME_NONNULL_END
