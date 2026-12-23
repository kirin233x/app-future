#import "KRTrackerModule.h"
#import "KRModuleSupport.h"

/// 默认实现：只打日志
@interface KRLogTrackerAdapter : NSObject <KRTrackerAdapter>
@end

@implementation KRLogTrackerAdapter
- (void)track:(NSString *)name type:(NSString *)type params:(NSDictionary *)params time:(long long)timeMillis {
    NSLog(@"[Tracker] [%@] %@ %@", type, name, params);
}
- (void)setUserId:(NSString *)userId { NSLog(@"[Tracker] userId=%@", userId); }
- (void)setCommonParams:(NSDictionary *)params { NSLog(@"[Tracker] common=%@", params); }
@end

static id<KRTrackerAdapter> gAdapter;
static id<KRCrashAdapter> gCrashAdapter;

@implementation KRTrackerModule

+ (id<KRTrackerAdapter>)adapter {
    if (!gAdapter) gAdapter = [KRLogTrackerAdapter new];
    return gAdapter;
}

+ (void)setAdapter:(id<KRTrackerAdapter>)adapter { gAdapter = adapter; }

+ (id<KRCrashAdapter>)crashAdapter { return gCrashAdapter; }

+ (void)setCrashAdapter:(id<KRCrashAdapter>)adapter { gCrashAdapter = adapter; }

- (id)track:(NSDictionary *)args {
    NSDictionary *p = KRArgs(args);
    NSDictionary *params = [p[@"params"] isKindOfClass:[NSDictionary class]] ? p[@"params"] : @{};
    [KRTrackerModule.adapter track:KRStr(p[@"name"]) type:KRStr(p[@"type"]) params:params time:[p[@"time"] longLongValue]];
    return nil;
}

- (id)setUserId:(NSDictionary *)args {
    NSString *uid = KRStr(KRArgs(args)[@"userId"]);
    if ([KRTrackerModule.adapter respondsToSelector:@selector(setUserId:)]) [KRTrackerModule.adapter setUserId:uid.length ? uid : nil];
    return nil;
}

- (id)setCommonParams:(NSDictionary *)args {
    id params = KRArgs(args)[@"params"];
    if ([KRTrackerModule.adapter respondsToSelector:@selector(setCommonParams:)] && [params isKindOfClass:[NSDictionary class]]) {
        [KRTrackerModule.adapter setCommonParams:params];
    }
    return nil;
}

- (id)crash:(NSDictionary *)args {
    NSDictionary *p = KRArgs(args);
    NSDictionary *context = [p[@"context"] isKindOfClass:[NSDictionary class]] ? p[@"context"] : @{};
    [KRTrackerModule.crashAdapter report:KRStr(p[@"kind"]) type:KRStr(p[@"type"]) message:KRStr(p[@"message"]) stack:KRStr(p[@"stack"]) context:context];
    return nil;
}

- (id)setCrashUserId:(NSDictionary *)args {
    NSString *uid = KRStr(KRArgs(args)[@"userId"]);
    if ([KRTrackerModule.crashAdapter respondsToSelector:@selector(setCrashUserId:)]) [KRTrackerModule.crashAdapter setCrashUserId:uid.length ? uid : nil];
    return nil;
}

- (id)flush:(NSDictionary *)args {
    if ([KRTrackerModule.adapter respondsToSelector:@selector(flush)]) [KRTrackerModule.adapter flush];
    return nil;
}

@end
