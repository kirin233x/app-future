#import "KRHttpModule.h"
#import "KRModuleSupport.h"
#import "iosApp-Swift.h"

/// 网络 Module：参数解析与回调在这里，请求由 Swift 的 KRAlamofireClient（Alamofire）执行。
@implementation KRHttpModule

- (id)request:(NSDictionary *)args {
    NSDictionary *p = KRArgs(args);
    KuiklyRenderCallback cb = KRCallback(args);
    [[KRAlamofireClient shared] request:KRStr(p[@"id"]) params:p onEvent:^(NSString *json) {
        if (cb) cb(json);
    }];
    return nil;
}

- (id)cancel:(NSDictionary *)args {
    [[KRAlamofireClient shared] cancel:KRStr(KRArgs(args)[@"id"])];
    return nil;
}

@end
