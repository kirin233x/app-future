#import "KRModuleSupport.h"

NSDictionary *KRArgs(NSDictionary *args) {
    id raw = args[KR_PARAM_KEY];
    if ([raw isKindOfClass:[NSDictionary class]]) return raw;
    if (![raw isKindOfClass:[NSString class]] || [raw length] == 0) return @{};
    id obj = [NSJSONSerialization JSONObjectWithData:[(NSString *)raw dataUsingEncoding:NSUTF8StringEncoding] options:0 error:nil];
    return [obj isKindOfClass:[NSDictionary class]] ? obj : @{};
}

KuiklyRenderCallback KRCallback(NSDictionary *args) {
    return args[KR_CALLBACK_KEY];
}

NSString *KRStr(id v) {
    if (!v || v == [NSNull null]) return @"";
    return [v isKindOfClass:[NSString class]] ? v : [v description];
}

NSString *KRJSONString(id obj) {
    if (![NSJSONSerialization isValidJSONObject:obj]) return @"{}";
    NSData *data = [NSJSONSerialization dataWithJSONObject:obj options:0 error:nil];
    return data ? [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding] : @"{}";
}

void KRReply(KuiklyRenderCallback cb, NSDictionary *data) {
    if (!cb) return;
    NSString *text = KRJSONString(data);
    if ([NSThread isMainThread]) cb(text);
    else dispatch_async(dispatch_get_main_queue(), ^{ cb(text); });
}

NSDictionary *KROk(NSDictionary *extra) {
    NSMutableDictionary *d = [NSMutableDictionary dictionaryWithDictionary:extra ?: @{}];
    d[@"ok"] = @YES;
    return d;
}

NSDictionary *KRFail(NSString *code, NSString *message) {
    return @{ @"ok": @NO, @"code": code ?: @"unknown", @"message": message ?: @"" };
}
