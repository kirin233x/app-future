#import "KRPageStack.h"
#import "KRModuleSupport.h"
#import "KRNativeHost.h"
#import "KuiklyRenderViewController.h"
#import "NativeDemoViewController.h"
#import <objc/runtime.h>

static NSString *const kHomePage = @"home";
static const NSTimeInterval kTransitionDuration = 0.3; // 与 Android integers.xml、鸿蒙 PageStack.ets 一致

/// 挂在 VC 上的路由信息
@interface KRRouteInfo : NSObject
@property (nonatomic, copy) NSString *routeId;
@property (nonatomic, copy) NSString *page;
@property (nonatomic, copy) NSString *transition;
@end
@implementation KRRouteInfo
@end

static const void *kRouteInfoKey = &kRouteInfoKey;

/// 不是经路由打开的 VC（第三方 SDK 等）也给一个 id，保证退栈级数正确
static KRRouteInfo *RouteInfo(UIViewController *vc) {
    KRRouteInfo *info = objc_getAssociatedObject(vc, kRouteInfoKey);
    if (!info) {
        info = [KRRouteInfo new];
        info.routeId = NSUUID.UUID.UUIDString;
        info.page = [@"native/" stringByAppendingString:NSStringFromClass(vc.class)];
        info.transition = @"slide";
        objc_setAssociatedObject(vc, kRouteInfoKey, info, OBJC_ASSOCIATION_RETAIN_NONATOMIC);
    }
    return info;
}

/// 底部弹出 / 淡入，以及对应的反向动画（右滑用系统默认的）
@interface KRRouteAnimator : NSObject <UIViewControllerAnimatedTransitioning>
@property (nonatomic, assign) BOOL fade;
@property (nonatomic, assign) BOOL pop;
@end

@implementation KRRouteAnimator

- (NSTimeInterval)transitionDuration:(id<UIViewControllerContextTransitioning>)ctx { return kTransitionDuration; }

- (void)animateTransition:(id<UIViewControllerContextTransitioning>)ctx {
    UIView *container = ctx.containerView;
    UIView *from = [ctx viewForKey:UITransitionContextFromViewKey];
    UIView *to = [ctx viewForKey:UITransitionContextToViewKey];
    to.frame = [ctx finalFrameForViewController:[ctx viewControllerForKey:UITransitionContextToViewControllerKey]];
    UIView *moving = self.pop ? from : to;
    if (self.pop) [container insertSubview:to belowSubview:from]; else [container addSubview:to];

    CGAffineTransform away = CGAffineTransformMakeTranslation(0, CGRectGetHeight(container.bounds));
    void (^hidden)(void) = ^{ if (self.fade) moving.alpha = 0; else moving.transform = away; };
    void (^shown)(void) = ^{ moving.alpha = 1; moving.transform = CGAffineTransformIdentity; };
    if (!self.pop) hidden();
    [UIView animateWithDuration:kTransitionDuration delay:0 options:UIViewAnimationOptionCurveEaseInOut animations:self.pop ? hidden : shown completion:^(BOOL finished) {
        shown();
        [ctx completeTransition:!ctx.transitionWasCancelled];
    }];
}

@end

@interface KRPageStack () <UINavigationControllerDelegate, UIGestureRecognizerDelegate>
@property (nonatomic, weak) UINavigationController *nav;
@end

@implementation KRPageStack {
    NSMutableArray<NSDictionary *> *_queue;
    BOOL _waiting;
    NSInteger _ack;
}

+ (instancetype)shared {
    static KRPageStack *s;
    static dispatch_once_t once;
    dispatch_once(&once, ^{ s = [KRPageStack new]; });
    return s;
}

- (instancetype)init {
    if (self = [super init]) _queue = [NSMutableArray array];
    return self;
}

- (void)attach:(UINavigationController *)navigation {
    self.nav = navigation;
    navigation.delegate = self;
    // 导航栏隐藏后系统会停用侧滑返回，需要自己接管 delegate
    navigation.interactivePopGestureRecognizer.delegate = self;
    [self mark:navigation.viewControllers.firstObject routeId:NSUUID.UUID.UUIDString page:kHomePage transition:@"fade"];
    [self sync];
}

- (void)mark:(UIViewController *)vc routeId:(NSString *)routeId page:(NSString *)page transition:(NSString *)transition {
    KRRouteInfo *info = RouteInfo(vc);
    if (routeId.length) info.routeId = routeId;
    info.page = page;
    info.transition = transition.length ? transition : @"slide";
}

#pragma mark - 指令

- (void)navigate:(NSDictionary *)command {
    [_queue addObject:command];
    [self drain];
}

/// 转场进行中再改栈会让 UIKit 状态错乱：排队等上一次转场结束
- (void)drain {
    if (_waiting) return;
    while (_queue.count && self.nav) {
        id<UIViewControllerTransitionCoordinator> running = self.nav.transitionCoordinator;
        if (running) {
            _waiting = YES;
            __weak typeof(self) weakSelf = self;
            void (^resume)(void) = ^{
                dispatch_async(dispatch_get_main_queue(), ^{
                    __strong typeof(weakSelf) s = weakSelf;
                    if (!s) return;
                    s->_waiting = NO;
                    [s drain];
                });
            };
            BOOL queued = [running animateAlongsideTransition:nil completion:^(id<UIViewControllerTransitionCoordinatorContext> ctx) { resume(); }];
            if (!queued) resume();
            return;
        }
        NSDictionary *command = _queue.firstObject;
        [_queue removeObjectAtIndex:0];
        [self execute:command];
        if (command[@"seq"]) _ack = [command[@"seq"] integerValue];
        [self sync];
    }
}

- (void)execute:(NSDictionary *)c {
    NSString *op = KRStr(c[@"op"]);
    NSArray<UIViewController *> *stack = self.nav.viewControllers;
    // 分享面板盖在上面时先收起，否则新页面会开在它下面。选图、拍照不能收：它们被收起时没有回调，共享层会一直等
    if ([self.nav.presentedViewController isKindOfClass:UIActivityViewController.class]) [self.nav dismissViewControllerAnimated:NO completion:nil];
    if ([op isEqualToString:@"push"] || [op isEqualToString:@"replace"]) {
        [self open:c replace:[op isEqualToString:@"replace"]];
    } else if ([op isEqualToString:@"back"]) {
        NSString *from = KRStr(c[@"from"]);
        if (from.length && [self indexOfRoute:from] == NSNotFound) return; // 发起页已经关闭
        NSInteger delta = c[@"delta"] ? [c[@"delta"] integerValue] : 1;
        [self popToIndex:MAX(0, (NSInteger)stack.count - 1 - delta)];
    } else if ([op isEqualToString:@"backTo"]) {
        NSUInteger i = [self indexOfRoute:KRStr(c[@"target"])];
        if (i != NSNotFound) [self popToIndex:i];
    } else if ([op isEqualToString:@"main"]) {
        NSString *page = KRStr(c[@"page"]);
        NSUInteger i = [stack indexOfObjectPassingTest:^BOOL(UIViewController *vc, NSUInteger idx, BOOL *stop) {
            return [RouteInfo(vc).page isEqualToString:page];
        }];
        if (i != NSNotFound) {
            [self popToIndex:i];
        } else {
            UIViewController *home = [self controllerForPage:page params:@{}];
            [self mark:home routeId:KRStr(c[@"id"]) page:page transition:@"fade"];
            [self.nav setViewControllers:@[home] animated:YES];
        }
    }
}

- (void)open:(NSDictionary *)c replace:(BOOL)replace {
    NSString *page = KRStr(c[@"page"]);
    NSArray<UIViewController *> *stack = self.nav.viewControllers;
    if ([page isEqualToString:@"native/app_settings"]) {
        // 系统设置不属于本 App 的页面栈
        [UIApplication.sharedApplication openURL:[NSURL URLWithString:UIApplicationOpenSettingsURLString] options:@{} completionHandler:nil];
        if (replace) [self popToIndex:(NSInteger)stack.count - 2];
        return;
    }
    NSDictionary *params = [c[@"params"] isKindOfClass:NSDictionary.class] ? c[@"params"] : @{};
    UIViewController *vc = [self controllerForPage:page params:params];
    [self mark:vc routeId:KRStr(c[@"id"]) page:page transition:KRStr(c[@"transition"])];
    BOOL animated = ![RouteInfo(vc).transition isEqualToString:@"none"];
    if (replace && stack.count) {
        NSMutableArray<UIViewController *> *next = [stack mutableCopy];
        next[next.count - 1] = vc;
        [self.nav setViewControllers:next animated:animated];
    } else {
        [self.nav pushViewController:vc animated:animated];
    }
}

- (UIViewController *)controllerForPage:(NSString *)page params:(NSDictionary *)params {
    if ([page hasPrefix:@"native/"]) return [[NativeDemoViewController alloc] initWithName:[page substringFromIndex:7] params:params];
    return [[KuiklyRenderViewController alloc] initWithPageName:page pageData:params];
}

- (void)popToIndex:(NSInteger)index {
    NSArray<UIViewController *> *stack = self.nav.viewControllers;
    if (index < 0 || index >= (NSInteger)stack.count - 1) return;
    BOOL animated = ![RouteInfo(stack.lastObject).transition isEqualToString:@"none"];
    [self.nav popToViewController:stack[index] animated:animated];
}

- (NSUInteger)indexOfRoute:(NSString *)routeId {
    return [self.nav.viewControllers indexOfObjectPassingTest:^BOOL(UIViewController *vc, NSUInteger idx, BOOL *stop) {
        return [RouteInfo(vc).routeId isEqualToString:routeId];
    }];
}

- (void)sync {
    NSMutableArray *entries = [NSMutableArray array];
    for (UIViewController *vc in self.nav.viewControllers) {
        [entries addObject:@{@"id": RouteInfo(vc).routeId, @"page": RouteInfo(vc).page}];
    }
    [KRAppApi call:@"router.sync" params:@{@"ack": @(_ack), @"entries": entries} completion:^(NSDictionary *r) {}];
}

- (void)openLink:(NSString *)url source:(NSString *)source {
    [KRAppApi call:@"router.openUrl" params:@{@"url": url ?: @"", @"source": source ?: @"link"} completion:^(NSDictionary *r) {}];
}

#pragma mark - UINavigationControllerDelegate

- (void)navigationController:(UINavigationController *)nav didShowViewController:(UIViewController *)vc animated:(BOOL)animated {
    [self sync];
}

- (id<UIViewControllerAnimatedTransitioning>)navigationController:(UINavigationController *)nav
                                  animationControllerForOperation:(UINavigationControllerOperation)operation
                                               fromViewController:(UIViewController *)from
                                                 toViewController:(UIViewController *)to {
    // 侧滑返回跟手，只能用系统动画
    UIGestureRecognizerState state = nav.interactivePopGestureRecognizer.state;
    if (state == UIGestureRecognizerStateBegan || state == UIGestureRecognizerStateChanged) return nil;
    BOOL pop = operation == UINavigationControllerOperationPop;
    NSString *transition = RouteInfo(pop ? from : to).transition;
    BOOL fade = [transition isEqualToString:@"fade"];
    if (!fade && ![transition isEqualToString:@"bottom"]) return nil;
    KRRouteAnimator *animator = [KRRouteAnimator new];
    animator.fade = fade;
    animator.pop = pop;
    return animator;
}

#pragma mark - UIGestureRecognizerDelegate

- (BOOL)gestureRecognizerShouldBegin:(UIGestureRecognizer *)gesture {
    // 根页面上触发侧滑会让导航控制器卡死
    return self.nav.viewControllers.count > 1 && !self.nav.transitionCoordinator;
}

@end
