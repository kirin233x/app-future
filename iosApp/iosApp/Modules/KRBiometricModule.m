#import "KRBiometricModule.h"
#import "KRModuleSupport.h"
#import <LocalAuthentication/LocalAuthentication.h>

@implementation KRBiometricModule

static NSString *BiometryType(LAContext *ctx) {
    if (@available(iOS 11.0, *)) {
        switch (ctx.biometryType) {
            case LABiometryTypeFaceID: return @"face";
            case LABiometryTypeTouchID: return @"fingerprint";
            default: break;
        }
    }
    return @"none";
}

+ (NSString *)codeOf:(NSError *)error {
    switch (error.code) {
        case LAErrorUserCancel: case LAErrorSystemCancel: case LAErrorAppCancel: case LAErrorUserFallback: return @"cancelled";
        case LAErrorAuthenticationFailed: return @"failed";
        case LAErrorBiometryLockout: return @"locked";
        case LAErrorBiometryNotAvailable: case LAErrorBiometryNotEnrolled: return @"not_available";
        default: return @"error";
    }
}

- (id)availability:(NSDictionary *)args {
    LAContext *ctx = [LAContext new];
    NSError *error = nil;
    BOOL can = [ctx canEvaluatePolicy:LAPolicyDeviceOwnerAuthenticationWithBiometrics error:&error];
    NSString *reason = nil;
    if (!can) {
        switch (error.code) {
            case LAErrorBiometryNotEnrolled: reason = @"not_enrolled"; break;
            case LAErrorBiometryLockout: reason = @"locked"; break;
            case LAErrorBiometryNotAvailable: reason = @"not_supported"; break;
            default: reason = @"unknown"; break;
        }
    }
    NSMutableDictionary *r = [NSMutableDictionary dictionaryWithDictionary:@{@"available": @(can), @"type": BiometryType(ctx)}];
    if (reason) r[@"reason"] = reason;
    KRReply(KRCallback(args), KROk(r));
    return nil;
}

- (id)authenticate:(NSDictionary *)args {
    NSString *reason = KRStr(KRArgs(args)[@"reason"]);
    if (reason.length == 0) reason = @"验证身份";
    KuiklyRenderCallback cb = KRCallback(args);
    LAContext *ctx = [LAContext new];
    ctx.localizedCancelTitle = @"取消";
    NSError *error = nil;
    if (![ctx canEvaluatePolicy:LAPolicyDeviceOwnerAuthenticationWithBiometrics error:&error]) {
        NSString *code = error.code == LAErrorBiometryLockout ? @"locked" : @"not_available";
        KRReply(cb, KRFail(code, error.localizedDescription ?: @"设备未开启生物识别"));
        return nil;
    }
    [ctx evaluatePolicy:LAPolicyDeviceOwnerAuthenticationWithBiometrics localizedReason:reason reply:^(BOOL success, NSError *err) {
        if (success) { KRReply(cb, KROk(nil)); return; }
        KRReply(cb, KRFail([KRBiometricModule codeOf:err], err.localizedDescription ?: @""));
    }];
    return nil;
}

@end
