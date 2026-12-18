#import <Foundation/Foundation.h>
#import <OpenKuiklyIOSRender/KRBaseModule.h>

NS_ASSUME_NONNULL_BEGIN

/// 选图 / 拍照（PHPickerViewController / UIImagePickerController）。类名 = 共享层 NativeModuleNames.MEDIA。
/// 协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）
@interface KRMediaModule : KRBaseModule
@end

NS_ASSUME_NONNULL_END
