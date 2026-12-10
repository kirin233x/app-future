#import "AppDelegate.h"
#import "AppPageData.h"
#import "KuiklyRenderViewController.h"
#import <MMKV/MMKV.h>

@implementation AppDelegate

- (BOOL)application:(UIApplication *)application didFinishLaunchingWithOptions:(NSDictionary *)launchOptions {
    // 原生 SDK 初始化放这里（MMKV 必须在任何 Kuikly 页面之前初始化）
    [MMKV initializeMMKV:nil];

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
