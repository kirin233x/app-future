#import "AppDelegate.h"
#import "AppPageData.h"
#import "KuiklyRenderViewController.h"
#import <MMKV/MMKV.h>
#import "KRNativeHost.h"
#import "KRPageStack.h"
#import "KRCrashCatcher.h"

@implementation AppDelegate

- (BOOL)application:(UIApplication *)application didFinishLaunchingWithOptions:(NSDictionary *)launchOptions {
    // 最先安装：后面任何一步初始化崩溃都要有记录
    [KRCrashCatcher install];
    // 原生 SDK 初始化放这里（MMKV 必须在任何 Kuikly 页面之前初始化）
    [MMKV initializeMMKV:nil];
    // 共享层运行时：登录态 / 环境 / 埋点等在这里初始化一次，Kuikly 页面与原生页面共用（docs/guide/native-page.md）
    [SharedAppHost.shared startHost:[KRNativeHost shared] config:[AppPageData runtimeConfigJSON]];

    // 首页 "home"（shared-ui-kuikly 的 Pages.HOME）
    KuiklyRenderViewController *root = [[KuiklyRenderViewController alloc] initWithPageName:@"home" pageData:@{}];
    UINavigationController *nav = [[UINavigationController alloc] initWithRootViewController:root];
    nav.navigationBarHidden = YES;
    [[KRPageStack shared] attach:nav];

    self.window = [[UIWindow alloc] initWithFrame:[UIScreen mainScreen].bounds];
    self.window.rootViewController = nav;
    [self.window makeKeyAndVisible];
    return YES;
}

#pragma mark - 外部链接（冷启动时系统在 didFinishLaunching 之后调用，此时主页已在栈底）

/// carai://page?k=v
- (BOOL)application:(UIApplication *)app openURL:(NSURL *)url options:(NSDictionary<UIApplicationOpenURLOptionsKey, id> *)options {
    [[KRPageStack shared] openLink:url.absoluteString source:@"link"];
    return YES;
}

/// Universal Links（需要 Associated Domains，见 docs/modules/router.md「接入域名」）
- (BOOL)application:(UIApplication *)application
    continueUserActivity:(NSUserActivity *)userActivity
      restorationHandler:(void (^)(NSArray<id<UIUserActivityRestoring>> *restorableObjects))restorationHandler {
    if (![userActivity.activityType isEqualToString:NSUserActivityTypeBrowsingWeb] || !userActivity.webpageURL) return NO;
    [[KRPageStack shared] openLink:userActivity.webpageURL.absoluteString source:@"link"];
    return YES;
}

@end
