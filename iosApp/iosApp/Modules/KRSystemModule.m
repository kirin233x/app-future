#import "KRSystemModule.h"
#import "KRModuleSupport.h"
#import <UIKit/UIKit.h>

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

@end
