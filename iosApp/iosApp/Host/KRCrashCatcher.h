#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

/// iOS 崩溃捕获。只负责把现场写成文件（Documents/crash/<时间>.json），脱敏、合并、上报在下次启动时由共享层 CrashReporter 完成。
/// - ObjC / Swift 桥接出的 NSException：写完交还给之前的 handler
/// - Kotlin 未捕获异常：渲染层通知后进程必定退出（Kotlin/Native 的 terminateWithUnhandledException），所以这里同步写文件，
///   也没有机会在当前页面显示错误页；调试包改为下次启动时显示上次的崩溃
/// - 不捕获：Mach 异常与信号类崩溃（野指针、Swift 强制解包、内存超限被杀）。自己写信号处理器很容易在处理器里二次崩溃，
///   需要时接 Bugly / PLCrashReporter，见 docs/modules/crash.md
@interface KRCrashCatcher : NSObject
/// 在 didFinishLaunching 第一行调用
+ (void)install;
@end

NS_ASSUME_NONNULL_END
