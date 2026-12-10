#import <Foundation/Foundation.h>
#import <OpenKuiklyIOSRender/KRBaseModule.h>

NS_ASSUME_NONNULL_BEGIN

/// 共享层 KeyValueStore 的原生实现（MMKV）。
/// 类名必须等于共享层 KvModule.MODULE_NAME（"KRKVModule"），iOS 按类名自动发现 Module。
@interface KRKVModule : KRBaseModule
@end

NS_ASSUME_NONNULL_END
