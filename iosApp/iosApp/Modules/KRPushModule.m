#import "KRPushModule.h"
#import "KRModuleSupport.h"
#import "KRPageStack.h"
#import <UIKit/UIKit.h>
#import <UserNotifications/UserNotifications.h>

@interface KRNotificationDelegate : NSObject <UNUserNotificationCenterDelegate>
@end

@implementation KRNotificationDelegate

/// App 在前台时系统默认不展示，车辆提醒需要让用户看到
- (void)userNotificationCenter:(UNUserNotificationCenter *)center
       willPresentNotification:(UNNotification *)notification
         withCompletionHandler:(void (^)(UNNotificationPresentationOptions))completionHandler {
    // 进度更新只进通知中心，不反复弹横幅
    if ([notification.request.content.threadIdentifier isEqualToString:@"progress"]) {
        completionHandler(UNNotificationPresentationOptionList);
        return;
    }
    completionHandler(UNNotificationPresentationOptionBanner | UNNotificationPresentationOptionList | UNNotificationPresentationOptionSound);
}

/// 点击通知：本地通知与远程推送都从 link 字段取链接，走路由的外部链接校验
- (void)userNotificationCenter:(UNUserNotificationCenter *)center
    didReceiveNotificationResponse:(UNNotificationResponse *)response
             withCompletionHandler:(void (^)(void))completionHandler {
    NSString *link = KRStr(response.notification.request.content.userInfo[@"link"]);
    if (link.length && [response.actionIdentifier isEqualToString:UNNotificationDefaultActionIdentifier]) {
        dispatch_async(dispatch_get_main_queue(), ^{ [[KRPageStack shared] openLink:link source:@"push"]; });
    }
    completionHandler();
}

@end

static NSMutableArray<KuiklyRenderCallback> *gPending;
static KRNotificationDelegate *gDelegate;

@implementation KRPushModule

+ (void)install {
    // center 只弱引用 delegate
    gDelegate = [KRNotificationDelegate new];
    [UNUserNotificationCenter currentNotificationCenter].delegate = gDelegate;
}

- (id)register:(NSDictionary *)args {
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(dispatch_get_main_queue(), ^{
        if (!gPending) gPending = [NSMutableArray array];
        if (cb) [gPending addObject:cb];
        [[UIApplication sharedApplication] registerForRemoteNotifications];
    });
    return nil;
}

+ (void)didRegisterWithDeviceToken:(NSData *)deviceToken {
    const unsigned char *bytes = deviceToken.bytes;
    NSMutableString *token = [NSMutableString stringWithCapacity:deviceToken.length * 2];
    for (NSUInteger i = 0; i < deviceToken.length; i++) [token appendFormat:@"%02x", bytes[i]];
#if DEBUG
    NSString *provider = @"apns_sandbox"; // 开发证书的令牌只能用沙盒环境下发
#else
    NSString *provider = @"apns";
#endif
    [self finish:KROk(@{@"provider": provider, @"token": token})];
}

+ (void)didFailToRegister:(NSError *)error {
    [self finish:KRFail(@"failed", error.localizedDescription)];
}

+ (void)finish:(NSDictionary *)result {
    NSArray *callbacks = [gPending copy];
    [gPending removeAllObjects];
    for (KuiklyRenderCallback cb in callbacks) KRReply(cb, result);
}

- (id)show:(NSDictionary *)args {
    NSDictionary *a = KRArgs(args);
    NSString *channel = KRStr(a[@"channel"]);
    UNMutableNotificationContent *content = [UNMutableNotificationContent new];
    content.title = KRStr(a[@"title"]);
    content.body = KRStr(a[@"body"]);
    content.threadIdentifier = channel;
    // 充电进度：没有进度条，靠标题里的百分比；锁屏实时活动要单独的 Widget Extension，见 docs/modules/notify.md
    BOOL progress = [channel isEqualToString:@"progress"];
    if (progress) content.interruptionLevel = UNNotificationInterruptionLevelPassive;
    if (!progress && ![channel isEqualToString:@"marketing"]) content.sound = [UNNotificationSound defaultSound];
    if (KRStr(a[@"link"]).length) content.userInfo = @{@"link": KRStr(a[@"link"])};
    UNNotificationRequest *request = [UNNotificationRequest requestWithIdentifier:KRStr(a[@"id"]) content:content trigger:nil];
    [[UNUserNotificationCenter currentNotificationCenter] addNotificationRequest:request withCompletionHandler:nil];
    return nil;
}

- (id)cancel:(NSDictionary *)args {
    NSArray *ids = @[KRStr(KRArgs(args)[@"id"])];
    [[UNUserNotificationCenter currentNotificationCenter] removeDeliveredNotificationsWithIdentifiers:ids];
    return nil;
}

- (id)cancelAll:(NSDictionary *)args {
    [[UNUserNotificationCenter currentNotificationCenter] removeAllDeliveredNotifications];
    return nil;
}

- (id)setBadge:(NSDictionary *)args {
    NSInteger count = [KRArgs(args)[@"count"] integerValue];
    dispatch_async(dispatch_get_main_queue(), ^{ [UIApplication sharedApplication].applicationIconBadgeNumber = count; });
    return nil;
}

@end
