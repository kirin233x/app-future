#import "AppDelegate.h"
#import "AppPageData.h"
#import "KuiklyRenderViewController.h"
#import <MMKV/MMKV.h>
#import "KRNativeHost.h"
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

    self.window = [[UIWindow alloc] initWithFrame:[UIScreen mainScreen].bounds];
    self.window.rootViewController = nav;
    [self.window makeKeyAndVisible];
    return YES;
}

@end
