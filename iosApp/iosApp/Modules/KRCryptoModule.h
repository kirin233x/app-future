#import <Foundation/Foundation.h>
#import <OpenKuiklyIOSRender/KRBaseModule.h>

NS_ASSUME_NONNULL_BEGIN

/// 类名必须等于共享层 CryptoModule.MODULE_NAME（"KRCryptoModule"），iOS 按类名自动发现 Module。
/// 协议见 shared-uikit/src/commonMain/kotlin/com/carai/app/uikit/bridge/CryptoBridge.kt（System 见 SystemBridge.kt）
@interface KRCryptoModule : KRBaseModule
@end

NS_ASSUME_NONNULL_END
