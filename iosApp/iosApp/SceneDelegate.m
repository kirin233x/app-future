#import "SceneDelegate.h"
#import "AppDelegate.h"
#import "KuiklyRenderViewController.h"
#import "KRPageStack.h"
#import <shared/shared.h>

@implementation SceneDelegate

- (void)scene:(UIScene *)scene willConnectToSession:(UISceneSession *)session options:(UISceneConnectionOptions *)options {
    if (![scene isKindOfClass:UIWindowScene.class]) return;
    // 要显示界面了；后台拉起（静默推送、蓝牙）时不会走到这里
    [SharedAppHost.shared launchReason:@"normal"];
    AppDelegate *app = (AppDelegate *)UIApplication.sharedApplication.delegate;
    // 系统回收过界面再重连时沿用原来的页面栈，用户回来还在原来的页面
    UIViewController *root = app.window.rootViewController;
    app.window.rootViewController = nil;
    if (!root) {
        // 首页 "home"（shared-ui-kuikly 的 Pages.HOME）
        KuiklyRenderViewController *home = [[KuiklyRenderViewController alloc] initWithPageName:@"home" pageData:@{}];
        UINavigationController *nav = [[UINavigationController alloc] initWithRootViewController:home];
        nav.navigationBarHidden = YES;
        [[KRPageStack shared] attach:nav];
        root = nav;
    }
    self.window = [[UIWindow alloc] initWithWindowScene:(UIWindowScene *)scene];
    self.window.rootViewController = root;
    app.window = self.window;
    [self.window makeKeyAndVisible];

    // 冷启动带着链接进来：此时主页已在栈底
    if (options.URLContexts.count) [self scene:scene openURLContexts:options.URLContexts];
    if (options.shortcutItem) [self openShortcut:options.shortcutItem];
    for (NSUserActivity *activity in options.userActivities) [self scene:scene continueUserActivity:activity];
}

#pragma mark - 外部链接

/// 长按桌面图标的菜单（KRSystemModule 的 setShortcuts）
- (void)windowScene:(UIWindowScene *)windowScene
    performActionForShortcutItem:(UIApplicationShortcutItem *)shortcutItem
               completionHandler:(void (^)(BOOL succeeded))completionHandler {
    [self openShortcut:shortcutItem];
    completionHandler(YES);
}

- (void)openShortcut:(UIApplicationShortcutItem *)item {
    NSString *link = (NSString *)item.userInfo[@"link"];
    if (link.length) [[KRPageStack shared] openLink:link source:@"link"];
}

/// carai://page?k=v
- (void)scene:(UIScene *)scene openURLContexts:(NSSet<UIOpenURLContext *> *)contexts {
    [[KRPageStack shared] openLink:contexts.anyObject.URL.absoluteString source:@"link"];
}

/// Universal Links（需要 Associated Domains，见 docs/modules/router.md「接入域名」）
- (void)scene:(UIScene *)scene continueUserActivity:(NSUserActivity *)activity {
    if (![activity.activityType isEqualToString:NSUserActivityTypeBrowsingWeb] || !activity.webpageURL) return;
    [[KRPageStack shared] openLink:activity.webpageURL.absoluteString source:@"link"];
}

@end
