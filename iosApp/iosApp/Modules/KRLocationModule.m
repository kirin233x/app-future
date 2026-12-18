#import "KRLocationModule.h"
#import "KRModuleSupport.h"
#import <CoreLocation/CoreLocation.h>

/// 一次定位请求（requestLocation 单次定位 + 超时）
@interface KRLocationTask : NSObject <CLLocationManagerDelegate>
@property (nonatomic, strong) CLLocationManager *manager;
@property (nonatomic, copy) void (^completion)(NSDictionary *result);
@end

@implementation KRLocationTask

- (void)startWithAccuracy:(NSString *)accuracy timeoutMs:(double)timeoutMs maxCacheAgeMs:(double)maxAge {
    self.manager = [CLLocationManager new];
    self.manager.delegate = self;
    if ([accuracy isEqualToString:@"high"]) self.manager.desiredAccuracy = kCLLocationAccuracyBest;
    else if ([accuracy isEqualToString:@"low"]) self.manager.desiredAccuracy = kCLLocationAccuracyKilometer;
    else self.manager.desiredAccuracy = kCLLocationAccuracyHundredMeters;

    CLLocation *cached = self.manager.location;
    if (cached && -[cached.timestamp timeIntervalSinceNow] * 1000 <= maxAge) {
        [self finish:[self toJson:cached]];
        return;
    }
    if (![CLLocationManager locationServicesEnabled]) {
        [self finish:KRFail(@"disabled", @"请打开系统定位服务")];
        return;
    }
    [self.manager requestLocation];
    __weak typeof(self) weakSelf = self;
    dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (int64_t)(timeoutMs * NSEC_PER_MSEC)), dispatch_get_main_queue(), ^{
        [weakSelf finish:KRFail(@"timeout", @"定位超时")];
    });
}

- (NSDictionary *)toJson:(CLLocation *)l {
    return KROk(@{
        @"latitude": @(l.coordinate.latitude), @"longitude": @(l.coordinate.longitude),
        @"accuracy": @(l.horizontalAccuracy), @"altitude": @(l.altitude),
        @"speed": @(MAX(l.speed, 0)), @"time": @((long long)(l.timestamp.timeIntervalSince1970 * 1000)),
    });
}

- (void)finish:(NSDictionary *)result {
    if (!self.completion) return;
    void (^c)(NSDictionary *) = self.completion;
    self.completion = nil;
    self.manager.delegate = nil;
    c(result);
}

- (void)locationManager:(CLLocationManager *)manager didUpdateLocations:(NSArray<CLLocation *> *)locations {
    if (locations.lastObject) [self finish:[self toJson:locations.lastObject]];
}

- (void)locationManager:(CLLocationManager *)manager didFailWithError:(NSError *)error {
    NSString *code = error.code == kCLErrorDenied ? @"denied" : @"unavailable";
    [self finish:KRFail(code, error.localizedDescription)];
}

@end

/// 定位 Module（CoreLocation，WGS84）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）
@implementation KRLocationModule {
    NSMutableSet<KRLocationTask *> *_tasks;
}

- (id)current:(NSDictionary *)args {
    NSDictionary *p = KRArgs(args);
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(dispatch_get_main_queue(), ^{
        if (!self->_tasks) self->_tasks = [NSMutableSet set];
        KRLocationTask *task = [KRLocationTask new];
        [self->_tasks addObject:task];
        __weak typeof(self) weakSelf = self;
        __weak KRLocationTask *weakTask = task;
        task.completion = ^(NSDictionary *result) {
            KRReply(cb, result);
            typeof(self) strongSelf = weakSelf;
            if (strongSelf && weakTask) [strongSelf->_tasks removeObject:weakTask];
        };
        double timeout = p[@"timeoutMs"] ? [p[@"timeoutMs"] doubleValue] : 10000;
        double maxAge = p[@"maxCacheAgeMs"] ? [p[@"maxCacheAgeMs"] doubleValue] : 60000;
        [task startWithAccuracy:KRStr(p[@"accuracy"]) timeoutMs:timeout maxCacheAgeMs:maxAge];
    });
    return nil;
}

@end
