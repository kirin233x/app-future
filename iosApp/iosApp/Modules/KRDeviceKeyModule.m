#import "KRDeviceKeyModule.h"
#import "KRBiometricModule.h"
#import "KRModuleSupport.h"
#import <LocalAuthentication/LocalAuthentication.h>
#import <Security/Security.h>

/// 设备密钥 Module（异步单次）。私钥在安全隔区（Secure Enclave）里，每次签名都要当场验证指纹 / 面容
@implementation KRDeviceKeyModule

static NSMutableDictionary *KeyQuery(NSString *alias) {
    return [@{
        (__bridge id)kSecClass: (__bridge id)kSecClassKey,
        (__bridge id)kSecAttrKeyType: (__bridge id)kSecAttrKeyTypeECSECPrimeRandom,
        (__bridge id)kSecAttrApplicationTag: [alias dataUsingEncoding:NSUTF8StringEncoding],
    } mutableCopy];
}

/// 系统只给出公钥的 65 字节坐标，补上 P-256 的固定头就是标准的 SubjectPublicKeyInfo
static NSString *PublicKeyBase64(SecKeyRef privateKey) {
    SecKeyRef publicKey = SecKeyCopyPublicKey(privateKey);
    if (!publicKey) return nil;
    NSData *point = CFBridgingRelease(SecKeyCopyExternalRepresentation(publicKey, NULL));
    CFRelease(publicKey);
    if (!point) return nil;
    static const unsigned char header[] = {
        0x30, 0x59, 0x30, 0x13, 0x06, 0x07, 0x2A, 0x86, 0x48, 0xCE, 0x3D, 0x02, 0x01,
        0x06, 0x08, 0x2A, 0x86, 0x48, 0xCE, 0x3D, 0x03, 0x01, 0x07, 0x03, 0x42, 0x00,
    };
    NSMutableData *der = [NSMutableData dataWithBytes:header length:sizeof(header)];
    [der appendData:point];
    return [der base64EncodedStringWithOptions:0];
}

- (id)create:(NSDictionary *)args {
    NSString *alias = KRStr(KRArgs(args)[@"alias"]);
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{
        if (![[LAContext new] canEvaluatePolicy:LAPolicyDeviceOwnerAuthenticationWithBiometrics error:nil]) {
            KRReply(cb, KRFail(@"not_available", @"没有录入指纹或面容"));
            return;
        }
        SecItemDelete((__bridge CFDictionaryRef)KeyQuery(alias));
        // biometryCurrentSet：增删指纹或面容后密钥作废
        SecAccessControlRef access = SecAccessControlCreateWithFlags(NULL, kSecAttrAccessibleWhenUnlockedThisDeviceOnly,
                                                                     kSecAccessControlPrivateKeyUsage | kSecAccessControlBiometryCurrentSet, NULL);
        NSDictionary *attributes = @{
            (__bridge id)kSecAttrKeyType: (__bridge id)kSecAttrKeyTypeECSECPrimeRandom,
            (__bridge id)kSecAttrKeySizeInBits: @256,
            (__bridge id)kSecAttrTokenID: (__bridge id)kSecAttrTokenIDSecureEnclave,
            (__bridge id)kSecPrivateKeyAttrs: @{
                (__bridge id)kSecAttrIsPermanent: @YES,
                (__bridge id)kSecAttrApplicationTag: [alias dataUsingEncoding:NSUTF8StringEncoding],
                (__bridge id)kSecAttrAccessControl: (__bridge id)access,
            },
        };
        CFErrorRef error = NULL;
        SecKeyRef key = SecKeyCreateRandomKey((__bridge CFDictionaryRef)attributes, &error);
        CFRelease(access);
        NSString *publicKey = key ? PublicKeyBase64(key) : nil;
        if (key) CFRelease(key);
        NSString *message = error ? ((__bridge_transfer NSError *)error).localizedDescription : @"";
        KRReply(cb, publicKey ? KROk(@{@"publicKey": publicKey}) : KRFail(@"error", message));
    });
    return nil;
}

- (id)sign:(NSDictionary *)args {
    NSDictionary *a = KRArgs(args);
    NSString *alias = KRStr(a[@"alias"]);
    NSData *data = [KRStr(a[@"data"]) dataUsingEncoding:NSUTF8StringEncoding];
    KuiklyRenderCallback cb = KRCallback(args);
    LAContext *context = [LAContext new];
    context.localizedReason = KRStr(a[@"reason"]);
    // 签名会一直等到用户验证完，放在后台线程
    dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{
        NSError *unavailable = nil;
        if (![context canEvaluatePolicy:LAPolicyDeviceOwnerAuthenticationWithBiometrics error:&unavailable]) {
            KRReply(cb, KRFail(unavailable.code == LAErrorBiometryLockout ? @"locked" : @"not_available", unavailable.localizedDescription ?: @""));
            return;
        }
        NSMutableDictionary *query = KeyQuery(alias);
        query[(__bridge id)kSecReturnRef] = @YES;
        query[(__bridge id)kSecUseAuthenticationContext] = context;
        CFTypeRef key = NULL;
        // 指纹有变化时系统会让密钥失效，表现为找不到
        if (SecItemCopyMatching((__bridge CFDictionaryRef)query, &key) != errSecSuccess) {
            KRReply(cb, KRFail(@"key_lost", @"密钥不存在或已作废"));
            return;
        }
        CFErrorRef error = NULL;
        NSData *signature = CFBridgingRelease(SecKeyCreateSignature((SecKeyRef)key, kSecKeyAlgorithmECDSASignatureMessageX962SHA256, (__bridge CFDataRef)data, &error));
        CFRelease(key);
        if (signature) {
            KRReply(cb, KROk(@{@"signature": [signature base64EncodedStringWithOptions:0]}));
            return;
        }
        NSError *e = (__bridge_transfer NSError *)error;
        BOOL fromPrompt = [e.domain isEqualToString:LAErrorDomain];
        KRReply(cb, KRFail(fromPrompt ? [KRBiometricModule codeOf:e] : @"key_lost", e.localizedDescription ?: @""));
    });
    return nil;
}

- (id)remove:(NSDictionary *)args {
    SecItemDelete((__bridge CFDictionaryRef)KeyQuery(KRStr(KRArgs(args)[@"alias"])));
    return nil;
}

@end
