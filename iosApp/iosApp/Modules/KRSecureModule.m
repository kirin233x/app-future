#import "KRSecureModule.h"
#import "KRModuleSupport.h"
#import <Security/Security.h>

/// Keychain，同步调用。首次解锁后可读（后台被推送唤醒时也能取到令牌），不随备份迁移到其他设备
@implementation KRSecureModule

static NSMutableDictionary *Query(NSString *key) {
    NSMutableDictionary *q = [@{
        (__bridge id)kSecClass: (__bridge id)kSecClassGenericPassword,
        (__bridge id)kSecAttrService: @"com.carai.app.secure",
    } mutableCopy];
    if (key.length) q[(__bridge id)kSecAttrAccount] = key;
    return q;
}

- (id)get:(NSDictionary *)args {
    NSMutableDictionary *q = Query(KRStr(KRArgs(args)[@"key"]));
    q[(__bridge id)kSecReturnData] = @YES;
    q[(__bridge id)kSecMatchLimit] = (__bridge id)kSecMatchLimitOne;
    CFTypeRef out = NULL;
    OSStatus status = SecItemCopyMatching((__bridge CFDictionaryRef)q, &out);
    NSData *data = CFBridgingRelease(out);
    NSString *value = status == errSecSuccess && data ? [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding] : nil;
    return KRJSONString(value ? KROk(@{@"value": value}) : KRFail(@"missing", @""));
}

- (id)put:(NSDictionary *)args {
    NSDictionary *a = KRArgs(args);
    NSMutableDictionary *q = Query(KRStr(a[@"key"]));
    NSDictionary *attrs = @{
        (__bridge id)kSecValueData: [KRStr(a[@"value"]) dataUsingEncoding:NSUTF8StringEncoding],
        (__bridge id)kSecAttrAccessible: (__bridge id)kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
    };
    OSStatus status = SecItemUpdate((__bridge CFDictionaryRef)q, (__bridge CFDictionaryRef)attrs);
    if (status == errSecItemNotFound) {
        [q addEntriesFromDictionary:attrs];
        status = SecItemAdd((__bridge CFDictionaryRef)q, NULL);
    }
    return KRJSONString(status == errSecSuccess ? KROk(nil) : KRFail(@"keychain", [NSString stringWithFormat:@"OSStatus %d", (int)status]));
}

- (id)remove:(NSDictionary *)args {
    SecItemDelete((__bridge CFDictionaryRef)Query(KRStr(KRArgs(args)[@"key"])));
    return KRJSONString(KROk(nil));
}

- (id)clear:(NSDictionary *)args {
    SecItemDelete((__bridge CFDictionaryRef)Query(nil));
    return KRJSONString(KROk(nil));
}

@end
