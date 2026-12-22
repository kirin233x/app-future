#import "KRRouterHandler.h"
#import "KuiklyRenderViewController.h"
#import "NativeDemoViewController.h"

@implementation KRRouterHandler

+ (void)load {
    [KRRouterModule registerRouterHandler:[self new]];
}

/// `native/` 前缀打开原生页面（与共享层 core 的 NativePages 对应），其余打开 Kuikly 容器
- (void)openPageWithName:(NSString *)pageName pageData:(NSDictionary *)pageData controller:(UIViewController *)controller {
    // 共享层 RouteParams.REPLACE：用新页面替换当前页（登录 / 协议页完成后回到目标页）
    BOOL replace = [[NSString stringWithFormat:@"%@", pageData[@"_replace"] ?: @""] isEqualToString:@"1"];
    UIViewController *vc;
    if ([pageName hasPrefix:@"native/"]) {
        NSString *name = [pageName substringFromIndex:7];
        if ([name isEqualToString:@"app_settings"]) {
            [[UIApplication sharedApplication] openURL:[NSURL URLWithString:UIApplicationOpenSettingsURLString] options:@{} completionHandler:nil];
            if (replace) [self closePage:controller];
            return;
        }
        vc = [[NativeDemoViewController alloc] initWithName:name params:pageData];
    } else {
        vc = [[KuiklyRenderViewController alloc] initWithPageName:pageName pageData:pageData];
    }
    UINavigationController *nav = controller.navigationController;
    NSUInteger index = [nav.viewControllers indexOfObject:controller];
    if (replace && nav && index != NSNotFound) {
        NSMutableArray<UIViewController *> *stack = [nav.viewControllers mutableCopy];
        stack[index] = vc;
        [nav setViewControllers:stack animated:YES];
    } else {
        [nav pushViewController:vc animated:YES];
    }
}

- (void)closePage:(UIViewController *)controller {
    if (controller.navigationController.viewControllers.count <= 1) {
        [controller dismissViewControllerAnimated:YES completion:nil];
    } else {
        [controller.navigationController popViewControllerAnimated:YES];
    }
}

@end
