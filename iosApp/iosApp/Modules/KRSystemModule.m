#import "KRSystemModule.h"
#import "KRModuleSupport.h"
#import <UIKit/UIKit.h>
#import "KRPageStack.h"
#import "KRSystemObserver.h"
#import <Network/Network.h>
#import <WebKit/WebKit.h>

static BOOL gDarkContent = YES;
static UIInterfaceOrientationMask gOrientations = 0;
static BOOL gSecure = NO;
static UIView *gCover;
/// 调整前的系统亮度；iOS 没有「恢复系统亮度」的接口，要自己还原
static CGFloat gSavedBrightness = -1;
static UIViewController *TopController(void);

@implementation KRSystemModule

+ (BOOL)statusBarDarkContent { return gDarkContent; }
+ (UIInterfaceOrientationMask)lockedOrientations { return gOrientations; }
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

- (id)navigate:(NSDictionary *)args {
    NSDictionary *command = KRArgs(args);
    dispatch_async(dispatch_get_main_queue(), ^{ [[KRPageStack shared] navigate:command]; });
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

- (id)setKeepScreenOn:(NSDictionary *)args {
    BOOL on = [KRArgs(args)[@"on"] boolValue];
    dispatch_async(dispatch_get_main_queue(), ^{ [UIApplication sharedApplication].idleTimerDisabled = on; });
    return nil;
}

- (id)setBrightness:(NSDictionary *)args {
    double value = [KRArgs(args)[@"value"] doubleValue];
    dispatch_async(dispatch_get_main_queue(), ^{
        UIScreen *screen = TopController().view.window.windowScene.screen ?: UIScreen.mainScreen;
        if (value >= 0) {
            if (gSavedBrightness < 0) gSavedBrightness = screen.brightness;
            screen.brightness = value;
        } else if (gSavedBrightness >= 0) {
            screen.brightness = gSavedBrightness;
            gSavedBrightness = -1;
        }
    });
    return nil;
}

/// iOS 不能禁止截屏：切到后台时用毛玻璃盖住窗口，任务列表里看不到内容
- (id)setSecureScreen:(NSDictionary *)args {
    BOOL on = [KRArgs(args)[@"on"] boolValue];
    dispatch_async(dispatch_get_main_queue(), ^{
        static dispatch_once_t once;
        dispatch_once(&once, ^{
            NSNotificationCenter *center = NSNotificationCenter.defaultCenter;
            [center addObserverForName:UISceneWillDeactivateNotification object:nil queue:NSOperationQueue.mainQueue usingBlock:^(NSNotification *n) {
                UIWindow *window = TopController().view.window;
                if (!gSecure || !window || gCover) return;
                gCover = [[UIVisualEffectView alloc] initWithEffect:[UIBlurEffect effectWithStyle:UIBlurEffectStyleSystemThickMaterial]];
                gCover.frame = window.bounds;
                gCover.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
                [window addSubview:gCover];
            }];
            [center addObserverForName:UISceneDidActivateNotification object:nil queue:NSOperationQueue.mainQueue usingBlock:^(NSNotification *n) {
                [gCover removeFromSuperview];
                gCover = nil;
            }];
        });
        gSecure = on;
    });
    return nil;
}

- (id)setOrientation:(NSDictionary *)args {
    NSString *o = KRStr(KRArgs(args)[@"orientation"]);
    dispatch_async(dispatch_get_main_queue(), ^{
        gOrientations = [o isEqualToString:@"landscape"] ? UIInterfaceOrientationMaskLandscape : [o isEqualToString:@"portrait"] ? UIInterfaceOrientationMaskPortrait : 0;
        UIViewController *top = TopController();
        UIWindow *window = top.view.window;
        UIInterfaceOrientationMask mask = [[UIApplication sharedApplication].delegate application:[UIApplication sharedApplication] supportedInterfaceOrientationsForWindow:window];
        if (@available(iOS 16.0, *)) {
            [top.navigationController ?: top setNeedsUpdateOfSupportedInterfaceOrientations];
            UIWindowSceneGeometryPreferencesIOS *preferences = [[UIWindowSceneGeometryPreferencesIOS alloc] initWithInterfaceOrientations:mask];
            [window.windowScene requestGeometryUpdateWithPreferences:preferences errorHandler:^(NSError *error) {}];
        } else {
            UIInterfaceOrientation target = mask == UIInterfaceOrientationMaskLandscape ? UIInterfaceOrientationLandscapeRight : UIInterfaceOrientationPortrait;
            if (mask != UIInterfaceOrientationMaskAll) [UIDevice.currentDevice setValue:@(target) forKey:@"orientation"];
            [UIViewController attemptRotationToDeviceOrientation];
        }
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

/// 长按桌面图标的菜单；点击由 SceneDelegate 当作外部链接打开
- (id)setShortcuts:(NSDictionary *)args {
    NSArray *items = KRArgs(args)[@"items"];
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(dispatch_get_main_queue(), ^{
        NSMutableArray<UIApplicationShortcutItem *> *shortcuts = [NSMutableArray array];
        for (NSDictionary *o in [items isKindOfClass:NSArray.class] ? items : @[]) {
            [shortcuts addObject:[[UIApplicationShortcutItem alloc] initWithType:KRStr(o[@"id"])
                                                                  localizedTitle:KRStr(o[@"title"])
                                                               localizedSubtitle:nil
                                                                            icon:nil
                                                                        userInfo:@{@"link": KRStr(o[@"link"])}]];
        }
        [UIApplication sharedApplication].shortcutItems = shortcuts;
        KRReply(cb, KROk(@{}));
    });
    return nil;
}

/// 由启动任务决定什么时候初始化，这里只写怎么初始化（docs/modules/startup.md）
- (id)initSdk:(NSDictionary *)args {
    NSString *name = KRStr(KRArgs(args)[@"id"]);
    KuiklyRenderCallback cb = KRCallback(args);
    if (![name isEqualToString:@"web_engine"]) {
        KRReply(cb, KRFail(@"unsupported", [NSString stringWithFormat:@"没有接入 %@", name]));
        return nil;
    }
    dispatch_async(dispatch_get_main_queue(), ^{
        // 创建一次再释放，网页进程会留着给后面用
        WKWebView *web = [[WKWebView alloc] initWithFrame:CGRectZero];
        [web loadHTMLString:@"" baseURL:nil];
        KRReply(cb, KROk(nil));
    });
    return nil;
}

- (id)canPinShortcut:(NSDictionary *)args {
    KRReply(KRCallback(args), KROk(@{@"can": @NO}));
    return nil;
}

- (id)pinShortcut:(NSDictionary *)args {
    KRReply(KRCallback(args), KRFail(@"unsupported", @"iOS 不支持把快捷方式放到桌面"));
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
