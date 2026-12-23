#import "KRSystemModule.h"
#import "KRModuleSupport.h"
#import <UIKit/UIKit.h>
#import "KRRouterHandler.h"
#import "KRSystemObserver.h"
#import <Network/Network.h>

static BOOL gDarkContent = YES;
static UIViewController *TopController(void);

@implementation KRSystemModule

+ (BOOL)statusBarDarkContent { return gDarkContent; }
+ (UIViewController *)topController { return TopController(); }

static UIViewController *TopController(void) {
    UIWindow *window = nil;
    for (UIScene *scene in [UIApplication sharedApplication].connectedScenes) {
        if ([scene isKindOfClass:[UIWindowScene class]]) {
            for (UIWindow *w in ((UIWindowScene *)scene).windows) { if (w.isKeyWindow) { window = w; break; } }
        }
    }
    if (!window) window = [UIApplication sharedApplication].delegate.window;
    UIViewController *vc = window.rootViewController;
    while (vc.presentedViewController) vc = vc.presentedViewController;
    if ([vc isKindOfClass:[UINavigationController class]]) vc = ((UINavigationController *)vc).topViewController;
    return vc;
}

- (id)setStatusBarStyle:(NSDictionary *)args {
    gDarkContent = [KRArgs(args)[@"darkContent"] boolValue];
    dispatch_async(dispatch_get_main_queue(), ^{
        UIViewController *top = TopController();
        [top setNeedsStatusBarAppearanceUpdate];
        [top.navigationController setNeedsStatusBarAppearanceUpdate];
    });
    return nil;
}

- (id)openAppSettings:(NSDictionary *)args {
    dispatch_async(dispatch_get_main_queue(), ^{
        [[UIApplication sharedApplication] openURL:[NSURL URLWithString:UIApplicationOpenSettingsURLString] options:@{} completionHandler:nil];
    });
    return nil;
}

- (id)copyToClipboard:(NSDictionary *)args {
    NSString *text = KRStr(KRArgs(args)[@"text"]);
    dispatch_async(dispatch_get_main_queue(), ^{ [UIPasteboard generalPasteboard].string = text; });
    return nil;
}

/// 原生页面发起的路由（Kuikly 页面走 Kuikly 自带 RouterModule），落到同一个 KRRouterHandler
- (id)openPage:(NSDictionary *)args {
    NSDictionary *a = KRArgs(args);
    NSString *page = KRStr(a[@"page"]);
    NSDictionary *params = [a[@"params"] isKindOfClass:[NSDictionary class]] ? a[@"params"] : @{};
    dispatch_async(dispatch_get_main_queue(), ^{
        [[KRRouterHandler new] openPageWithName:page pageData:params controller:TopController()];
    });
    return nil;
}

- (id)closePage:(NSDictionary *)args {
    dispatch_async(dispatch_get_main_queue(), ^{
        [[KRRouterHandler new] closePage:TopController()];
    });
    return nil;
}

- (id)dial:(NSDictionary *)args {
    NSString *phone = [[KRStr(KRArgs(args)[@"phone"]) componentsSeparatedByCharactersInSet:[NSCharacterSet whitespaceCharacterSet]] componentsJoinedByString:@""];
    NSURL *url = [NSURL URLWithString:[@"tel:" stringByAppendingString:phone]];
    dispatch_async(dispatch_get_main_queue(), ^{
        if (url) [[UIApplication sharedApplication] openURL:url options:@{} completionHandler:nil];
    });
    return nil;
}

- (id)share:(NSDictionary *)args {
    NSDictionary *a = KRArgs(args);
    NSMutableArray *items = [NSMutableArray array];
    if (KRStr(a[@"text"]).length) [items addObject:KRStr(a[@"text"])];
    NSURL *link = KRStr(a[@"url"]).length ? [NSURL URLWithString:KRStr(a[@"url"])] : nil;
    if (link) [items addObject:link];
    dispatch_async(dispatch_get_main_queue(), ^{
        if (items.count == 0) return;
        UIActivityViewController *vc = [[UIActivityViewController alloc] initWithActivityItems:items applicationActivities:nil];
        UIViewController *top = TopController();
        vc.popoverPresentationController.sourceView = top.view; // iPad
        vc.popoverPresentationController.sourceRect = CGRectMake(CGRectGetMidX(top.view.bounds), CGRectGetMaxY(top.view.bounds), 1, 1);
        [top presentViewController:vc animated:YES completion:nil];
    });
    return nil;
}

- (id)vibrate:(NSDictionary *)args {
    NSString *type = KRStr(KRArgs(args)[@"type"]);
    dispatch_async(dispatch_get_main_queue(), ^{
        if ([type isEqualToString:@"success"] || [type isEqualToString:@"warning"] || [type isEqualToString:@"error"]) {
            UINotificationFeedbackType t = [type isEqualToString:@"success"] ? UINotificationFeedbackTypeSuccess
                : [type isEqualToString:@"warning"] ? UINotificationFeedbackTypeWarning : UINotificationFeedbackTypeError;
            [[UINotificationFeedbackGenerator new] notificationOccurred:t];
        } else if ([type isEqualToString:@"selection"]) {
            [[UISelectionFeedbackGenerator new] selectionChanged];
        } else {
            UIImpactFeedbackStyle style = [type isEqualToString:@"heavy"] ? UIImpactFeedbackStyleHeavy
                : [type isEqualToString:@"medium"] ? UIImpactFeedbackStyleMedium : UIImpactFeedbackStyleLight;
            [[[UIImpactFeedbackGenerator alloc] initWithStyle:style] impactOccurred];
        }
    });
    return nil;
}

/// scheme 需在 Info.plist 的 LSApplicationQueriesSchemes 声明，否则恒为 NO
- (id)canOpenUrl:(NSDictionary *)args {
    NSURL *url = [NSURL URLWithString:KRStr(KRArgs(args)[@"url"])];
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(dispatch_get_main_queue(), ^{
        BOOL can = url && [[UIApplication sharedApplication] canOpenURL:url];
        KRReply(cb, KROk(@{@"can": @(can)}));
    });
    return nil;
}

- (id)openUrl:(NSDictionary *)args {
    NSURL *url = [NSURL URLWithString:KRStr(KRArgs(args)[@"url"])];
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(dispatch_get_main_queue(), ^{
        if (!url) { KRReply(cb, KROk(@{@"opened": @NO})); return; }
        [[UIApplication sharedApplication] openURL:url options:@{} completionHandler:^(BOOL success) {
            KRReply(cb, KROk(@{@"opened": @(success)}));
        }];
    });
    return nil;
}

- (id)networkType:(NSDictionary *)args {
    KuiklyRenderCallback cb = KRCallback(args);
    nw_path_monitor_t monitor = nw_path_monitor_create();
    dispatch_queue_t queue = dispatch_queue_create("carai.network", DISPATCH_QUEUE_SERIAL);
    nw_path_monitor_set_queue(monitor, queue);
    __block BOOL replied = NO;
    nw_path_monitor_set_update_handler(monitor, ^(nw_path_t path) {
        if (replied) return;
        replied = YES;
        NSString *type = @"unknown";
        if (nw_path_get_status(path) != nw_path_status_satisfied) type = @"none";
        else if (nw_path_uses_interface_type(path, nw_interface_type_wifi)) type = @"wifi";
        else if (nw_path_uses_interface_type(path, nw_interface_type_cellular)) type = @"cellular";
        else if (nw_path_uses_interface_type(path, nw_interface_type_wired)) type = @"ethernet";
        nw_path_monitor_cancel(monitor);
        KRReply(cb, KROk(@{@"type": type}));
    });
    nw_path_monitor_start(monitor);
    return nil;
}

/// 异步多次：{event:"progress", network, dark, language, fontScale}，只带变化的字段
- (id)observe:(NSDictionary *)args {
    KuiklyRenderCallback cb = KRCallback(args);
    [KRSystemObserver start:^(NSDictionary *state) { KRReply(cb, state); }];
    return nil;
}

- (id)cancelObserve:(NSDictionary *)args {
    [KRSystemObserver stop];
    return nil;
}

- (id)log:(NSDictionary *)args {
    NSDictionary *a = KRArgs(args);
    NSLog(@"[CarAI][%@][%@] %@", KRStr(a[@"level"]), KRStr(a[@"tag"]), KRStr(a[@"message"]));
    return nil;
}

@end
