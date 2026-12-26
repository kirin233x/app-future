#import "AppPageData.h"
#import <UIKit/UIKit.h>
#import <sys/sysctl.h>
#import <sys/utsname.h>
#import <unistd.h>
#import "KRSystemObserver.h"

@implementation AppPageData

/// 读取 iosApp/iosApp/AppConfig.plist（不入库，构建时由 Run Script 拷进 App 包）
static NSDictionary *LoadAppConfig(void) {
    static NSDictionary *conf;
    static dispatch_once_t once;
    dispatch_once(&once, ^{
        NSString *path = [[NSBundle mainBundle] pathForResource:@"AppConfig" ofType:@"plist"];
        conf = (path ? [NSDictionary dictionaryWithContentsOfFile:path] : nil) ?: @{};
    });
    return conf;
}

static NSString *DeviceModel(void) {
    struct utsname info;
    uname(&info);
    return [NSString stringWithCString:info.machine encoding:NSUTF8StringEncoding] ?: @"iPhone";
}

/// 进程启动的时刻（毫秒），用来统计冷启动耗时。系统可能提前预热进程，这时的耗时不代表用户等待，不统计
static NSString *ProcessStartMs(void) {
    if ([NSProcessInfo.processInfo.environment[@"ActivePrewarm"] isEqualToString:@"1"]) return @"0";
    struct kinfo_proc info;
    size_t size = sizeof(info);
    int name[] = {CTL_KERN, KERN_PROC, KERN_PROC_PID, getpid()};
    if (sysctl(name, 4, &info, &size, NULL, 0) != 0) return @"0";
    struct timeval start = info.kp_proc.p_starttime;
    return [NSString stringWithFormat:@"%lld", (long long)start.tv_sec * 1000 + start.tv_usec / 1000];
}

+ (NSDictionary *)withGlobalConfig:(NSDictionary *)pageData {
    NSMutableDictionary *data = [NSMutableDictionary dictionaryWithDictionary:pageData ?: @{}];
    [LoadAppConfig() enumerateKeysAndObjectsUsingBlock:^(id key, id obj, BOOL *stop) {
        // 全局配置优先：页面参数可能来自外部链接，不能改接口地址等配置
        data[key] = [obj description];
    }];
#if DEBUG
    data[@"debug"] = @"true";
#else
    data[@"debug"] = @"false";
#endif
    data[@"deviceModel"] = DeviceModel();
    data[@"versionCode"] = [NSBundle.mainBundle objectForInfoDictionaryKey:@"CFBundleVersion"] ?: @"0";
    data[@"brand"] = @"Apple";
    data[@"channel"] = @"appstore";
    // 系统深色 / 语言 / 字号的初始值；之后的变化由 KRSystemModule.observe 推送
    NSDictionary *system = [KRSystemObserver configState];
    data[@"isDarkMode"] = system[@"dark"];
    data[@"language"] = system[@"language"];
    data[@"fontScale"] = system[@"fontScale"];
    return data;
}

+ (NSString *)runtimeConfigJSON {
    NSMutableDictionary *conf = [NSMutableDictionary dictionaryWithDictionary:[self withGlobalConfig:@{}]];
    conf[@"platform"] = @"ios";
    conf[@"osVersion"] = UIDevice.currentDevice.systemVersion ?: @"";
    conf[@"appVersion"] = [NSBundle.mainBundle objectForInfoDictionaryKey:@"CFBundleShortVersionString"] ?: @"";
    conf[@"processStartMs"] = ProcessStartMs();
    CGSize size = UIScreen.mainScreen.bounds.size;
    conf[@"screenWidth"] = [NSString stringWithFormat:@"%.0f", size.width];
    conf[@"screenHeight"] = [NSString stringWithFormat:@"%.0f", size.height];
    NSData *json = [NSJSONSerialization dataWithJSONObject:conf options:0 error:nil];
    return json ? [[NSString alloc] initWithData:json encoding:NSUTF8StringEncoding] : @"{}";
}

@end
