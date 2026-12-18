#import "AppPageData.h"
#import <UIKit/UIKit.h>
#import <sys/utsname.h>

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

+ (NSDictionary *)withGlobalConfig:(NSDictionary *)pageData {
    NSMutableDictionary *data = [NSMutableDictionary dictionaryWithDictionary:pageData ?: @{}];
    [LoadAppConfig() enumerateKeysAndObjectsUsingBlock:^(id key, id obj, BOOL *stop) {
        if (!data[key]) data[key] = [obj description];
    }];
#if DEBUG
    data[@"debug"] = @"true";
#else
    data[@"debug"] = @"false";
#endif
    data[@"deviceModel"] = DeviceModel();
    // 系统深色模式（共享层 ThemeManager「跟随系统」用）
    data[@"isDarkMode"] = UIScreen.mainScreen.traitCollection.userInterfaceStyle == UIUserInterfaceStyleDark ? @"1" : @"0";
    return data;
}

@end
