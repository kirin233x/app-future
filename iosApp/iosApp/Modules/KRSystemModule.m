#import "KRSystemModule.h"
#import "KRModuleSupport.h"
#import <UIKit/UIKit.h>
#import "KRRouterHandler.h"

static BOOL gDarkContent = YES;

@implementation KRSystemModule

+ (BOOL)statusBarDarkContent { return gDarkContent; }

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

- (id)log:(NSDictionary *)args {
    NSDictionary *a = KRArgs(args);
    NSLog(@"[CarAI][%@][%@] %@", KRStr(a[@"level"]), KRStr(a[@"tag"]), KRStr(a[@"message"]));
    return nil;
}

@end
