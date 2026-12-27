#import "KRSystemObserver.h"
#import <UIKit/UIKit.h>
#import <Network/Network.h>

/// iOS 没有「系统深色变化」的通知，只能靠窗口里的 View 收到 trait 变化
@interface KRTraitProbe : UIView
@property (nonatomic, copy) void (^onChange)(void);
@end

@implementation KRTraitProbe
- (void)traitCollectionDidChange:(UITraitCollection *)previous {
    [super traitCollectionDidChange:previous];
    if (self.window && self.onChange) self.onChange();
}
@end

@implementation KRSystemObserver {
    void (^_emit)(NSDictionary *);
    NSMutableDictionary<NSString *, NSString *> *_last;
    NSString *_network;
    nw_path_monitor_t _monitor;
    KRTraitProbe *_probe;
}

+ (instancetype)shared {
    static KRSystemObserver *instance;
    static dispatch_once_t once;
    dispatch_once(&once, ^{ instance = [KRSystemObserver new]; });
    return instance;
}

+ (void)start:(void (^)(NSDictionary *))onChange {
    dispatch_async(dispatch_get_main_queue(), ^{ [[self shared] startWith:onChange]; });
}

+ (void)stop {
    dispatch_async(dispatch_get_main_queue(), ^{ [self shared]->_emit = nil; });
}

+ (NSDictionary<NSString *, NSString *> *)configState {
    KRTraitProbe *probe = [self shared]->_probe;
    UITraitCollection *traits = probe.window ? probe.traitCollection : UIScreen.mainScreen.traitCollection;
    CGFloat scale = [[UIFontMetrics defaultMetrics] scaledValueForValue:100] / 100;
    return @{
        @"dark": traits.userInterfaceStyle == UIUserInterfaceStyleDark ? @"1" : @"0",
        @"language": NSLocale.preferredLanguages.firstObject ?: @"zh-Hans",
        @"fontScale": [NSString stringWithFormat:@"%.2f", scale],
    };
}

- (void)startWith:(void (^)(NSDictionary *))onChange {
    _emit = [onChange copy];
    _last = [NSMutableDictionary dictionary];
    [self registerOnce];
    [self refreshConfig];
    [self onReduceMotion];
    [self onScreenReader];
    if (_network) [self push:@{@"network": _network}];
}

- (void)registerOnce {
    if (_monitor) return;
    NSNotificationCenter *center = NSNotificationCenter.defaultCenter;
    for (NSNotificationName name in @[UIContentSizeCategoryDidChangeNotification, NSCurrentLocaleDidChangeNotification]) {
        [center addObserver:self selector:@selector(refreshConfig) name:name object:nil];
    }
    [center addObserver:self selector:@selector(onReduceMotion) name:UIAccessibilityReduceMotionStatusDidChangeNotification object:nil];
    [center addObserver:self selector:@selector(onScreenReader) name:UIAccessibilityVoiceOverStatusDidChangeNotification object:nil];
    [center addObserver:self selector:@selector(onMemoryWarning) name:UIApplicationDidReceiveMemoryWarningNotification object:nil];
    // 用 WillEnterForeground / DidEnterBackground：下拉通知中心、来电横幅只是失去焦点，不算进后台
    [center addObserver:self selector:@selector(onForeground) name:UIApplicationWillEnterForegroundNotification object:nil];
    [center addObserver:self selector:@selector(onBackground) name:UIApplicationDidEnterBackgroundNotification object:nil];
    // 启动订阅时窗口还没创建，等第一次进前台再挂探针
    [center addObserver:self selector:@selector(onActive) name:UIApplicationDidBecomeActiveNotification object:nil];
    if (UIApplication.sharedApplication.applicationState == UIApplicationStateActive) [self onActive];

    _monitor = nw_path_monitor_create();
    nw_path_monitor_set_queue(_monitor, dispatch_get_main_queue());
    __weak typeof(self) weakSelf = self;
    nw_path_monitor_set_update_handler(_monitor, ^(nw_path_t path) { [weakSelf onPath:path]; });
    nw_path_monitor_start(_monitor);
}

- (void)onReduceMotion { [self push:@{@"reduceMotion": UIAccessibilityIsReduceMotionEnabled() ? @"1" : @"0"}]; }
- (void)onScreenReader { [self push:@{@"screenReader": UIAccessibilityIsVoiceOverRunning() ? @"1" : @"0"}]; }
/// 是事件不是状态，不经过 push 的去重。iOS 只有这一级，收到时已经很紧张
- (void)onMemoryWarning { if (_emit) _emit(@{@"event": @"progress", @"memory": @"critical"}); }
- (void)onForeground { [self push:@{@"foreground": @"1"}]; }
- (void)onBackground { [self push:@{@"foreground": @"0"}]; }

- (void)onActive {
    UIWindow *window = UIApplication.sharedApplication.delegate.window;
    if (!_probe && window) {
        _probe = [[KRTraitProbe alloc] initWithFrame:CGRectZero];
        _probe.userInteractionEnabled = NO;
        __weak typeof(self) weakSelf = self;
        _probe.onChange = ^{ [weakSelf refreshConfig]; };
        [window insertSubview:_probe atIndex:0];
    }
    [self refreshConfig];
}

- (void)refreshConfig {
    if (!NSThread.isMainThread) {
        dispatch_async(dispatch_get_main_queue(), ^{ [self refreshConfig]; });
        return;
    }
    // 退到后台时系统会来回切深浅色截图，不能当成用户改了设置；回前台时 onActive 会重新读
    if (UIApplication.sharedApplication.applicationState == UIApplicationStateBackground && _last.count) return;
    [self push:[KRSystemObserver configState]];
}

- (void)onPath:(nw_path_t)path {
    NSString *type = @"unknown";
    if (nw_path_get_status(path) != nw_path_status_satisfied) type = @"none";
    else if (nw_path_uses_interface_type(path, nw_interface_type_wifi)) type = @"wifi";
    else if (nw_path_uses_interface_type(path, nw_interface_type_cellular)) type = @"cellular";
    else if (nw_path_uses_interface_type(path, nw_interface_type_wired)) type = @"ethernet";
    _network = type;
    [self push:@{@"network": type}];
}

- (void)push:(NSDictionary<NSString *, NSString *> *)state {
    if (!_emit) return;
    NSMutableDictionary *changed = [NSMutableDictionary dictionary];
    [state enumerateKeysAndObjectsUsingBlock:^(NSString *key, NSString *value, BOOL *stop) {
        if (![self->_last[key] isEqualToString:value]) changed[key] = value;
    }];
    if (changed.count == 0) return;
    [_last addEntriesFromDictionary:changed];
    // 事件名固定为 progress：鸿蒙宿主通道收到其它事件会释放回调，三端保持一致
    changed[@"event"] = @"progress";
    _emit(changed);
}

@end
