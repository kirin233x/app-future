#import "KuiklyRenderViewController.h"
#import "AppPageData.h"
#import "KRSystemModule.h"
#import <OpenKuiklyIOSRender/KuiklyRenderViewControllerBaseDelegator.h>
#import <OpenKuiklyIOSRender/KuiklyRenderContextProtocol.h>

@interface KuiklyRenderViewController () <KuiklyRenderViewControllerBaseDelegatorDelegate>
@property (nonatomic, strong) KuiklyRenderViewControllerBaseDelegator *delegator;
@end

@implementation KuiklyRenderViewController

- (instancetype)initWithPageName:(NSString *)pageName pageData:(NSDictionary *)pageData {
    if (self = [super init]) {
        _delegator = [[KuiklyRenderViewControllerBaseDelegator alloc] initWithPageName:pageName
                                                                              pageData:[AppPageData withGlobalConfig:pageData]];
        _delegator.delegate = self;
    }
    return self;
}

- (void)viewDidLoad {
    [super viewDidLoad];
    self.view.backgroundColor = [UIColor colorNamed:@"LaunchBackground"];
    [self.delegator viewDidLoadWithView:self.view];
    [self.navigationController setNavigationBarHidden:YES animated:NO];
}

- (void)viewDidLayoutSubviews {
    [super viewDidLayoutSubviews];
    [self.delegator viewDidLayoutSubviews];
}

- (void)viewWillAppear:(BOOL)animated {
    [super viewWillAppear:animated];
    [self.delegator viewWillAppear];
    [self.navigationController setNavigationBarHidden:YES animated:NO];
}

- (void)viewDidAppear:(BOOL)animated {
    [super viewDidAppear:animated];
    [self.delegator viewDidAppear];
}

- (void)viewWillDisappear:(BOOL)animated {
    [super viewWillDisappear:animated];
    [self.delegator viewWillDisappear];
}

- (void)viewDidDisappear:(BOOL)animated {
    [super viewDidDisappear:animated];
    [self.delegator viewDidDisappear];
}

/// 状态栏文字颜色由共享层主题决定（KRSystemModule.setStatusBarStyle）
- (UIStatusBarStyle)preferredStatusBarStyle {
    return KRSystemModule.statusBarDarkContent ? UIStatusBarStyleDarkContent : UIStatusBarStyleLightContent;
}

#pragma mark - KuiklyRenderViewControllerBaseDelegatorDelegate

- (UIView *)createLoadingView {
    UIView *v = [[UIView alloc] init];
    v.backgroundColor = [UIColor colorNamed:@"LaunchBackground"];
    return v;
}

- (UIView *)createErrorView {
    UIView *v = [[UIView alloc] init];
    v.backgroundColor = [UIColor colorNamed:@"LaunchBackground"];
    return v;
}

/// 业务代码 framework 的名字，对应 shared-umbrella/build.gradle.kts 里 cocoapods.framework.baseName
- (void)fetchContextCodeWithPageName:(NSString *)pageName resultCallback:(KuiklyContextCodeCallback)callback {
    if (callback) {
        callback(@"shared", nil);
    }
}

- (void)onPageLoadComplete:(BOOL)isSucceed error:(NSError *)error mode:(KuiklyContextMode)mode {
    NSLog(@"[CarAI] page load complete: %d error: %@", isSucceed, error);
}

/// Kotlin 未捕获异常：先打日志（Xcode 控制台搜 [CarAI]），框架回调后会 crash
- (void)onUnhandledException:(NSString *)exReason stack:(NSString *)callstackStr mode:(KuiklyContextMode)mode {
    // 异常信息可能带用户数据，正式包不写进系统日志
#if DEBUG
    NSLog(@"[CarAI] Kotlin exception: %@\n%@", exReason, callstackStr);
#else
    NSLog(@"[CarAI] Kotlin exception, see crash record");
#endif
}

- (UIWindow *)viewControllerHostWindow {
    return self.view.window;
}

@end
