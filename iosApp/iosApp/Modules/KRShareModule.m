#import "KRShareModule.h"
#import "KRModuleSupport.h"
#import "KRSystemModule.h"

static NSMutableArray<id<KRShareAdapter>> *gAdapters;

@implementation KRShareModule

+ (void)addAdapter:(id<KRShareAdapter>)adapter {
    if (!gAdapters) gAdapters = [NSMutableArray array];
    [gAdapters addObject:adapter];
}

- (id)channels:(NSDictionary *)args {
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(dispatch_get_main_queue(), ^{
        NSMutableArray *ids = [NSMutableArray arrayWithObject:@"system"];
        for (id<KRShareAdapter> adapter in gAdapters) [ids addObjectsFromArray:[adapter channels]];
        KRReply(cb, KROk(@{@"channels": ids}));
    });
    return nil;
}

- (id)share:(NSDictionary *)args {
    NSDictionary *a = KRArgs(args);
    NSString *channel = KRStr(a[@"channel"]);
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(dispatch_get_main_queue(), ^{
        UIViewController *top = [KRSystemModule topController];
        if ([channel isEqualToString:@"system"]) { [self shareToSystem:a from:top callback:cb]; return; }
        for (id<KRShareAdapter> adapter in gAdapters) {
            if (![[adapter channels] containsObject:channel]) continue;
            [adapter share:channel content:a from:top done:^(NSString *code) { KRReply(cb, code ? KRFail(code, @"分享失败") : KROk(nil)); }];
            return;
        }
        KRReply(cb, KRFail(@"unsupported", [NSString stringWithFormat:@"没有接入 %@", channel]));
    });
    return nil;
}

- (void)shareToSystem:(NSDictionary *)a from:(UIViewController *)top callback:(KuiklyRenderCallback)cb {
    NSMutableArray *items = [NSMutableArray array];
    if ([KRStr(a[@"type"]) isEqualToString:@"image"]) {
        // 传文件地址而不是 UIImage，面板里才有「存储图像」
        [items addObject:[NSURL fileURLWithPath:KRStr(a[@"image"])]];
    } else {
        NSString *title = KRStr(a[@"title"]);
        NSURL *url = [NSURL URLWithString:KRStr(a[@"url"])];
        if (title.length) [items addObject:title];
        if (url) [items addObject:url];
    }
    UIActivityViewController *vc = [[UIActivityViewController alloc] initWithActivityItems:items applicationActivities:nil];
    vc.completionWithItemsHandler = ^(UIActivityType type, BOOL completed, NSArray *returned, NSError *error) {
        KRReply(cb, error ? KRFail(@"failed", error.localizedDescription) : (completed ? KROk(nil) : KRFail(@"cancelled", @"已取消")));
    };
    vc.popoverPresentationController.sourceView = top.view; // iPad
    vc.popoverPresentationController.sourceRect = CGRectMake(CGRectGetMidX(top.view.bounds), CGRectGetMaxY(top.view.bounds), 1, 1);
    [top presentViewController:vc animated:YES completion:nil];
}

@end
