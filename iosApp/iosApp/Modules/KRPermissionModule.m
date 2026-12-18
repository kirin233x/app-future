#import "KRPermissionModule.h"
#import "KRModuleSupport.h"
#import <AVFoundation/AVFoundation.h>
#import <CoreLocation/CoreLocation.h>
#import <Photos/Photos.h>
#import <UIKit/UIKit.h>
#import <UserNotifications/UserNotifications.h>

/// 定位权限需要 CLLocationManager 的 delegate 回调，单独封装
@interface KRLocationAuthRequester : NSObject <CLLocationManagerDelegate>
@property (nonatomic, strong) CLLocationManager *manager;
@property (nonatomic, copy) void (^done)(void);
@end

@implementation KRLocationAuthRequester
- (void)start {
    self.manager = [CLLocationManager new];
    self.manager.delegate = self;
    [self.manager requestWhenInUseAuthorization];
}
- (void)locationManagerDidChangeAuthorization:(CLLocationManager *)manager {
    if (manager.authorizationStatus == kCLAuthorizationStatusNotDetermined) return;
    if (self.done) { self.done(); self.done = nil; }
}
@end

/// 权限 Module（异步）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）。用到的权限都要在 Info.plist 写用途说明。
@implementation KRPermissionModule {
    NSMutableArray<KRLocationAuthRequester *> *_locationRequesters;
}

static NSString *AVStatus(AVAuthorizationStatus s) {
    switch (s) {
        case AVAuthorizationStatusAuthorized: return @"granted";
        case AVAuthorizationStatusDenied: return @"permanently_denied";
        case AVAuthorizationStatusRestricted: return @"restricted";
        default: return @"not_determined";
    }
}

static NSString *LocationStatus(CLAuthorizationStatus s) {
    switch (s) {
        case kCLAuthorizationStatusAuthorizedAlways:
        case kCLAuthorizationStatusAuthorizedWhenInUse: return @"granted";
        case kCLAuthorizationStatusDenied: return @"permanently_denied";
        case kCLAuthorizationStatusRestricted: return @"restricted";
        default: return @"not_determined";
    }
}

static NSString *PhotoStatus(PHAuthorizationStatus s) {
    switch (s) {
        case PHAuthorizationStatusAuthorized:
        case PHAuthorizationStatusLimited: return @"granted";
        case PHAuthorizationStatusDenied: return @"permanently_denied";
        case PHAuthorizationStatusRestricted: return @"restricted";
        default: return @"not_determined";
    }
}

static NSString *NotificationStatus(UNAuthorizationStatus s) {
    switch (s) {
        case UNAuthorizationStatusAuthorized:
        case UNAuthorizationStatusProvisional:
        case UNAuthorizationStatusEphemeral: return @"granted";
        case UNAuthorizationStatusDenied: return @"permanently_denied";
        default: return @"not_determined";
    }
}

/// iOS 拒绝后无法再次弹窗，所以 denied 一律视为 permanently_denied（需去设置页开启）
- (void)statusOf:(NSString *)p completion:(void (^)(NSString *))completion {
    if ([p isEqualToString:@"camera"]) {
        completion(AVStatus([AVCaptureDevice authorizationStatusForMediaType:AVMediaTypeVideo]));
    } else if ([p isEqualToString:@"microphone"]) {
        completion(AVStatus([AVCaptureDevice authorizationStatusForMediaType:AVMediaTypeAudio]));
    } else if ([p isEqualToString:@"location"]) {
        completion(LocationStatus([CLLocationManager new].authorizationStatus));
    } else if ([p isEqualToString:@"photos"]) {
        completion(PhotoStatus([PHPhotoLibrary authorizationStatusForAccessLevel:PHAccessLevelReadWrite]));
    } else if ([p isEqualToString:@"notifications"]) {
        [[UNUserNotificationCenter currentNotificationCenter] getNotificationSettingsWithCompletionHandler:^(UNNotificationSettings *s) {
            completion(NotificationStatus(s.authorizationStatus));
        }];
    } else {
        completion(@"denied");
    }
}

- (id)status:(NSDictionary *)args {
    KuiklyRenderCallback cb = KRCallback(args);
    [self statusOf:KRStr(KRArgs(args)[@"permission"]) completion:^(NSString *s) { KRReply(cb, KROk(@{ @"status": s })); }];
    return nil;
}

- (id)request:(NSDictionary *)args {
    NSString *p = KRStr(KRArgs(args)[@"permission"]);
    KuiklyRenderCallback cb = KRCallback(args);
    __weak typeof(self) weakSelf = self;
    void (^finish)(void) = ^{
        [weakSelf statusOf:p completion:^(NSString *s) { KRReply(cb, KROk(@{ @"status": s })); }];
    };
    [self statusOf:p completion:^(NSString *current) {
        if (![current isEqualToString:@"not_determined"]) { KRReply(cb, KROk(@{ @"status": current })); return; }
        dispatch_async(dispatch_get_main_queue(), ^{
            if ([p isEqualToString:@"camera"] || [p isEqualToString:@"microphone"]) {
                AVMediaType type = [p isEqualToString:@"camera"] ? AVMediaTypeVideo : AVMediaTypeAudio;
                [AVCaptureDevice requestAccessForMediaType:type completionHandler:^(BOOL granted) { finish(); }];
            } else if ([p isEqualToString:@"photos"]) {
                [PHPhotoLibrary requestAuthorizationForAccessLevel:PHAccessLevelReadWrite handler:^(PHAuthorizationStatus s) { finish(); }];
            } else if ([p isEqualToString:@"notifications"]) {
                [[UNUserNotificationCenter currentNotificationCenter] requestAuthorizationWithOptions:(UNAuthorizationOptionAlert | UNAuthorizationOptionSound | UNAuthorizationOptionBadge)
                                                                                    completionHandler:^(BOOL granted, NSError *error) { finish(); }];
            } else if ([p isEqualToString:@"location"]) {
                KRLocationAuthRequester *r = [KRLocationAuthRequester new];
                if (!self->_locationRequesters) self->_locationRequesters = [NSMutableArray array];
                [self->_locationRequesters addObject:r];
                __weak KRLocationAuthRequester *weakR = r;
                r.done = ^{
                    finish();
                    if (weakR) [weakSelf removeRequester:weakR];
                };
                [r start];
            } else {
                finish();
            }
        });
    }];
    return nil;
}

- (void)removeRequester:(KRLocationAuthRequester *)r {
    [_locationRequesters removeObject:r];
}

- (id)openSettings:(NSDictionary *)args {
    dispatch_async(dispatch_get_main_queue(), ^{
        [[UIApplication sharedApplication] openURL:[NSURL URLWithString:UIApplicationOpenSettingsURLString] options:@{} completionHandler:nil];
    });
    return nil;
}

@end
