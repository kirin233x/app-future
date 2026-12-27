#import "KRCrashCatcher.h"
#import "KRCrashPage.h"
#import <UIKit/UIKit.h>

static const NSUInteger kMaxStack = 20000;
static NSUncaughtExceptionHandler *gPrevious = NULL;

/// 与 KRFilesModule.filesDir 同一个目录，共享层从 filesDir/crash 读
static NSString *FilesPath(NSString *name) {
    NSString *files = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, YES).firstObject ?: @"";
    return [files stringByAppendingPathComponent:name];
}

static NSString *CrashDir(void) { return FilesPath(@"crash"); }

/// 连续几次没有启动成功，由共享层的 LaunchGuard 还原或清零。必须在初始化任何 SDK 之前，否则 SDK 崩溃时数不到
static void MarkLaunch(void) {
    NSString *path = FilesPath(@"launch/failures");
    [NSFileManager.defaultManager createDirectoryAtPath:path.stringByDeletingLastPathComponent withIntermediateDirectories:YES attributes:nil error:nil];
    NSInteger count = [NSString stringWithContentsOfFile:path encoding:NSUTF8StringEncoding error:nil].integerValue;
    [[NSString stringWithFormat:@"%ld", (long)count + 1] writeToFile:path atomically:YES encoding:NSUTF8StringEncoding error:nil];
}

static void WriteCrash(NSString *source, NSString *type, NSString *message, NSString *stack) {
    long long now = (long long)(NSDate.date.timeIntervalSince1970 * 1000);
    NSDictionary *crash = @{
        @"source": source,
        @"kind": @"FATAL",
        @"type": type ?: @"",
        @"message": message ?: @"",
        @"stack": stack.length > kMaxStack ? [stack substringToIndex:kMaxStack] : (stack ?: @""),
        @"time": @(now),
    };
    NSData *json = [NSJSONSerialization dataWithJSONObject:crash options:0 error:nil];
    [NSFileManager.defaultManager createDirectoryAtPath:CrashDir() withIntermediateDirectories:YES attributes:nil error:nil];
    NSString *name = [NSString stringWithFormat:@"%lld-%u.json", now, arc4random()];
    [json writeToFile:[CrashDir() stringByAppendingPathComponent:name] atomically:YES];
}

static void OnNativeException(NSException *e) {
    WriteCrash(@"ios", e.name, e.reason, [e.callStackSymbols componentsJoinedByString:@"\n"]);
    if (gPrevious) gPrevious(e);
}

@implementation KRCrashCatcher

+ (void)install {
    static dispatch_once_t once;
    dispatch_once(&once, ^{
        MarkLaunch();
        gPrevious = NSGetUncaughtExceptionHandler();
        NSSetUncaughtExceptionHandler(&OnNativeException);
        // 渲染层在抛出异常的线程上同步发这个通知（KuiklyRenderCore.m 的 kKuiklyFatalExceptionNotification），不用每个页面各接一次
        [NSNotificationCenter.defaultCenter addObserverForName:@"KuiklyFatalExceptionNotification" object:nil queue:nil usingBlock:^(NSNotification *note) {
            [self onKotlinException:note.userInfo[@"exception"]];
        }];
#if DEBUG
        [self showLastCrash];
#endif
    });
}

/// 内容是 Throwable.stackTraceToString()：第一行 "类名: 消息"，后面是堆栈
+ (void)onKotlinException:(NSString *)text {
    if (text.length == 0) return;
    NSRange lineEnd = [text rangeOfString:@"\n"];
    NSString *head = lineEnd.location == NSNotFound ? text : [text substringToIndex:lineEnd.location];
    NSRange colon = [head rangeOfString:@": "];
    NSString *type = colon.location == NSNotFound ? head : [head substringToIndex:colon.location];
    NSString *message = colon.location == NSNotFound ? @"" : [head substringFromIndex:NSMaxRange(colon)];
    WriteCrash(@"kuikly", type, message, text);
}

#if DEBUG
/// 现在就读：共享层启动时会导入并删除这些文件；等界面可见后再弹
+ (void)showLastCrash {
    NSArray<NSString *> *names = [[NSFileManager.defaultManager contentsOfDirectoryAtPath:CrashDir() error:nil] sortedArrayUsingSelector:@selector(compare:)];
    NSData *data = names.count ? [NSData dataWithContentsOfFile:[CrashDir() stringByAppendingPathComponent:names.lastObject]] : nil;
    id crash = data ? [NSJSONSerialization JSONObjectWithData:data options:0 error:nil] : nil;
    if (![crash isKindOfClass:[NSDictionary class]]) return;
    NSString *text = [NSString stringWithFormat:@"%@: %@\n\n%@", crash[@"type"], crash[@"message"], crash[@"stack"]];
    __block id token = [NSNotificationCenter.defaultCenter addObserverForName:UIApplicationDidBecomeActiveNotification object:nil queue:NSOperationQueue.mainQueue usingBlock:^(NSNotification *note) {
        [NSNotificationCenter.defaultCenter removeObserver:token];
        token = nil;
        [KRCrashPage presentWithText:text];
    }];
}
#endif

@end
