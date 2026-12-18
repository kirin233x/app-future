#import <Foundation/Foundation.h>
#import <OpenKuiklyIOSRender/KRBaseModule.h>

NS_ASSUME_NONNULL_BEGIN

/// 生物识别（LocalAuthentication：Face ID / Touch ID）。类名 = 共享层 NativeModuleNames.BIOMETRIC。
/// 协议见 docs/modules/bridge.md。Face ID 需要 Info.plist 的 NSFaceIDUsageDescription。
@interface KRBiometricModule : KRBaseModule
@end

NS_ASSUME_NONNULL_END
