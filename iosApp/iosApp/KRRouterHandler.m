#import "KRRouterHandler.h"
#import "KuiklyRenderViewController.h"
#import "NativeDemoViewController.h"

@implementation KRRouterHandler

+ (void)load {
    [KRRouterModule registerRouterHandler:[self new]];
}

/// `native/` 前缀打开原生页面（与共享层 core 的 NativePages 对应），其余打开 Kuikly 容器
- (void)openPageWithName:(NSString *)pageName pageData:(NSDictionary *)pageData controller:(UIViewController *)controller {
    UIViewController *vc;
    if ([pageName hasPrefix:@"native/"]) {
        NSString *name = [pageName substringFromIndex:7];
        if ([name isEqualToString:@"app_settings"]) {
            [[UIApplication sharedApplication] openURL:[NSURL URLWithString:UIApplicationOpenSettingsURLString] options:@{} completionHandler:nil];
            return;
        }
        vc = [[NativeDemoViewController alloc] initWithName:name params:pageData];
    } else {
        vc = [[KuiklyRenderViewController alloc] initWithPageName:pageName pageData:pageData];
    }
    [controller.navigationController pushViewController:vc animated:YES];
}

- (void)closePage:(UIViewController *)controller {
    if (controller.navigationController.viewControllers.count <= 1) {
        [controller dismissViewControllerAnimated:YES completion:nil];
    } else {
        [controller.navigationController popViewControllerAnimated:YES];
    }
}

@end
