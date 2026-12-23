#import <UIKit/UIKit.h>

NS_ASSUME_NONNULL_BEGIN

/// iOS 页面栈：执行共享层的导航指令（协议见 docs/modules/bridge.md 的 navigate），规则与 core 的 RouteStack.reduce 一致。
/// 栈就是 UINavigationController.viewControllers，每个 VC 上挂路由 id / 页面名 / 转场；一条指令只调用一次 UIKit，中间页不闪过。
/// 手势返回、原生页面自己 pop 都由 didShowViewController 感知，并经 `router.sync` 回报。只在主线程使用。
///
/// 新增原生页面：在 KRPageStack.m 的 controllerForPage:params: 里加分支。
@interface KRPageStack : NSObject
+ (instancetype)shared;
/// App 启动时调用一次；navigation 的根必须是主页
- (void)attach:(UINavigationController *)navigation;
- (void)navigate:(NSDictionary *)command;
/// 外部链接入口（scheme、Universal Links、推送、扫码）。source：link / push / h5 / scan，写进埋点
- (void)openLink:(NSString *)url source:(NSString *)source;
@end

NS_ASSUME_NONNULL_END
