#import "NativeDemoViewController.h"
#import "KRNativeHost.h"

@implementation NativeDemoViewController {
    NSString *_name;
    NSDictionary *_params;
    UILabel *_status;
    UILabel *_output;
    NSMutableArray<NSNumber *> *_subscriptions;
    NSDictionary *_session;
    NSDictionary *_env;
    NSDictionary *_theme;
    NSTimeInterval _enterTime;
}

- (instancetype)initWithName:(NSString *)name params:(NSDictionary *)params {
    if (self = [super init]) {
        _name = name;
        _params = params;
        _subscriptions = [NSMutableArray array];
    }
    return self;
}

- (NSString *)pageName { return [@"native/" stringByAppendingString:_name]; }

- (void)viewDidLoad {
    [super viewDidLoad];
    self.view.backgroundColor = [UIColor systemBackgroundColor];

    UILabel *title = [UILabel new];
    title.font = [UIFont boldSystemFontOfSize:20];
    title.text = [NSString stringWithFormat:@"iOS 原生页面（%@）", self.pageName];
    UILabel *params = [UILabel new];
    params.font = [UIFont systemFontOfSize:12];
    params.textColor = UIColor.secondaryLabelColor;
    params.numberOfLines = 0;
    params.text = [NSString stringWithFormat:@"参数：%@", _params];
    _status = [UILabel new];
    _status.numberOfLines = 0;
    _output = [UILabel new];
    _output.numberOfLines = 0;
    _output.font = [UIFont systemFontOfSize:12];

    NSMutableArray *views = [NSMutableArray arrayWithObjects:title, params, _status, nil];
    [views addObject:[self button:@"Mock 登录（13812345678 / 123456）" action:@selector(login)]];
    [views addObject:[self button:@"退出登录" action:@selector(logout)]];
    [views addObject:[self button:@"切换深浅色" action:@selector(toggleTheme)]];
    [views addObject:[self button:@"埋点 click（native_demo_btn）" action:@selector(trackClick)]];
    [views addObject:[self button:@"打开 Kuikly 页面「个人资料」（需登录）" action:@selector(openProfile)]];
    [views addObject:[self button:@"app.info（可用接口清单）" action:@selector(appInfo)]];
    [views addObject:[self button:@"返回并带结果" action:@selector(goBack)]];
    [views addObject:[self button:@"回主页「服务」" action:@selector(goMain)]];
    [views addObject:_output];

    UIStackView *stack = [[UIStackView alloc] initWithArrangedSubviews:views];
    stack.axis = UILayoutConstraintAxisVertical;
    stack.alignment = UIStackViewAlignmentLeading;
    stack.spacing = 12;
    stack.translatesAutoresizingMaskIntoConstraints = NO;
    UIScrollView *scroll = [UIScrollView new];
    scroll.translatesAutoresizingMaskIntoConstraints = NO;
    [scroll addSubview:stack];
    [self.view addSubview:scroll];
    [NSLayoutConstraint activateConstraints:@[
        [scroll.topAnchor constraintEqualToAnchor:self.view.safeAreaLayoutGuide.topAnchor],
        [scroll.bottomAnchor constraintEqualToAnchor:self.view.bottomAnchor],
        [scroll.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor],
        [scroll.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor],
        [stack.topAnchor constraintEqualToAnchor:scroll.topAnchor constant:20],
        [stack.bottomAnchor constraintEqualToAnchor:scroll.bottomAnchor constant:-20],
        [stack.leadingAnchor constraintEqualToAnchor:scroll.leadingAnchor constant:20],
        [stack.widthAnchor constraintEqualToAnchor:scroll.widthAnchor constant:-40],
    ]];

    // 订阅共享状态：Kuikly 页面里登录 / 退出 / 切主题，这里同步刷新
    __weak typeof(self) weakSelf = self;
    [_subscriptions addObject:@([KRAppApi subscribe:@"session" handler:^(NSDictionary *r) { [weakSelf update:@"session" value:r[@"data"]]; }])];
    [_subscriptions addObject:@([KRAppApi subscribe:@"env" handler:^(NSDictionary *r) { [weakSelf update:@"env" value:r[@"data"]]; }])];
    [_subscriptions addObject:@([KRAppApi subscribe:@"theme" handler:^(NSDictionary *r) { [weakSelf update:@"theme" value:r[@"data"]]; }])];
}

- (void)dealloc {
    for (NSNumber *sid in _subscriptions) [KRAppApi cancel:sid.intValue];
}

- (void)viewDidAppear:(BOOL)animated {
    [super viewDidAppear:animated];
    _enterTime = NSDate.date.timeIntervalSince1970;
    [KRAppApi call:@"tracker.pageView" params:@{@"page": self.pageName} completion:^(NSDictionary *r) {}];
}

- (void)viewWillDisappear:(BOOL)animated {
    [super viewWillDisappear:animated];
    long long duration = (long long)((NSDate.date.timeIntervalSince1970 - _enterTime) * 1000);
    [KRAppApi call:@"tracker.pageLeave" params:@{@"page": self.pageName, @"durationMs": @(duration)} completion:^(NSDictionary *r) {}];
}

- (UIButton *)button:(NSString *)title action:(SEL)action {
    UIButton *b = [UIButton buttonWithType:UIButtonTypeSystem];
    [b setTitle:title forState:UIControlStateNormal];
    [b addTarget:self action:action forControlEvents:UIControlEventTouchUpInside];
    return b;
}

- (void)update:(NSString *)key value:(id)value {
    id v = [value isKindOfClass:[NSDictionary class]] ? value : nil;
    if ([key isEqualToString:@"session"]) _session = v;
    if ([key isEqualToString:@"env"]) _env = v;
    if ([key isEqualToString:@"theme"]) _theme = v;
    NSString *user = _session ? [NSString stringWithFormat:@"%@（%@）", _session[@"nickname"], _session[@"phone"]] : @"未登录";
    _status.text = [NSString stringWithFormat:@"登录态：%@\n环境：%@  %@\n主题：%@",
                    user, _env[@"name"] ?: @"-", _env[@"apiBaseUrl"] ?: @"", [_theme[@"dark"] boolValue] ? @"深色" : @"浅色"];
}

- (void)show:(NSDictionary *)r {
    BOOL ok = [r[@"ok"] boolValue];
    _output.text = ok ? [NSString stringWithFormat:@"%@", r[@"data"]] : [NSString stringWithFormat:@"失败：%@（%@）", r[@"message"], r[@"code"]];
}

- (void)login {
    __weak typeof(self) weakSelf = self;
    [KRAppApi call:@"auth.login" params:@{@"phone": @"13812345678", @"code": @"123456"} completion:^(NSDictionary *r) { [weakSelf show:r]; }];
}

- (void)logout {
    [KRAppApi call:@"auth.logout" params:nil completion:^(NSDictionary *r) {}];
}

- (void)toggleTheme {
    NSString *mode = [_theme[@"dark"] boolValue] ? @"light" : @"dark";
    [KRAppApi call:@"theme.set" params:@{@"mode": mode} completion:^(NSDictionary *r) {}];
}

- (void)trackClick {
    __weak typeof(self) weakSelf = self;
    [KRAppApi call:@"tracker.click" params:@{@"id": @"native_demo_btn", @"params": @{@"page": self.pageName}} completion:^(NSDictionary *r) { [weakSelf show:r]; }];
}

- (void)openProfile {
    // 经共享层路由：有前置条件（登录 / 协议 / 绑车）的页面会先跳引导页（与 Kuikly 页面同一套规则）
    [KRAppApi call:@"router.push" params:@{@"page": @"profile"} completion:^(NSDictionary *r) {}];
}

- (void)appInfo {
    __weak typeof(self) weakSelf = self;
    [KRAppApi call:@"app.info" params:nil completion:^(NSDictionary *r) { [weakSelf show:r]; }];
}

- (void)goBack {
    [KRAppApi call:@"router.back" params:@{@"result": @"来自原生页面"} completion:^(NSDictionary *r) {}];
}

- (void)goMain {
    [KRAppApi call:@"router.toMain" params:@{@"tab": @"service"} completion:^(NSDictionary *r) {}];
}

@end
