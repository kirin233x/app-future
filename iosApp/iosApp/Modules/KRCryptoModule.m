#import "KRCryptoModule.h"
#import "KRModuleSupport.h"
#import "iosApp-Swift.h"

/// 加解密 Module（同步）：实现在 Swift 的 KRCryptoHelper（CryptoKit / CommonCrypto / Security）
@implementation KRCryptoModule

- (id)aesEncrypt:(NSDictionary *)args { return [KRCryptoHelper call:@"aesEncrypt" params:KRArgs(args)]; }
- (id)aesDecrypt:(NSDictionary *)args { return [KRCryptoHelper call:@"aesDecrypt" params:KRArgs(args)]; }
- (id)rsaEncrypt:(NSDictionary *)args { return [KRCryptoHelper call:@"rsaEncrypt" params:KRArgs(args)]; }
- (id)randomBytes:(NSDictionary *)args { return [KRCryptoHelper call:@"randomBytes" params:KRArgs(args)]; }

@end
