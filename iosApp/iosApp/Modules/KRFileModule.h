#import <Foundation/Foundation.h>
#import <OpenKuiklyIOSRender/KRBaseModule.h>

NS_ASSUME_NONNULL_BEGIN

/// 类名必须等于共享层 FileModule.MODULE_NAME（"KRFileModule"），iOS 按类名自动发现 Module。
/// 协议见 shared-uikit/src/commonMain/kotlin/com/carai/app/uikit/bridge/FileBridge.kt（System 见 SystemBridge.kt）
@interface KRFileModule : KRBaseModule
@end

NS_ASSUME_NONNULL_END
