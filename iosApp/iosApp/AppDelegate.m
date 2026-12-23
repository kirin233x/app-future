#import "AppDelegate.h"
#import "AppPageData.h"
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

    return YES;
}

/// 窗口在 SceneDelegate 里创建（iOS 27 SDK 起必须用 Scene 生命周期，否则无法启动）
- (UISceneConfiguration *)application:(UIApplication *)application
    configurationForConnectingSceneSession:(UISceneSession *)session
                                   options:(UISceneConnectionOptions *)options {
    return [[UISceneConfiguration alloc] initWithName:@"Default" sessionRole:session.role];
}

/// 普通 iPhone 竖屏；iPad、iPhone Duo 展开后可以任意旋转。系统在折叠 / 展开时会重新询问
- (UIInterfaceOrientationMask)application:(UIApplication *)application supportedInterfaceOrientationsForWindow:(UIWindow *)window {
    CGSize size = (window.windowScene.screen ?: UIScreen.mainScreen).bounds.size;
    return MIN(size.width, size.height) >= 600 ? UIInterfaceOrientationMaskAll : UIInterfaceOrientationMaskPortrait;
}

@end
