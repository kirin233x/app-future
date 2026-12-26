#import "KRStorageModule.h"
#import "KRModuleSupport.h"
#import <SDWebImage/SDWebImage.h>
#import <WebKit/WebKit.h>

/// 存储统计与清理 Module（异步单次）。遍历目录在后台线程做
@implementation KRStorageModule

static NSString *CachesDir(void) {
    return NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, YES).firstObject;
}

static NSString *WebCacheDir(void) { return [CachesDir() stringByAppendingPathComponent:@"WebKit"]; }

static unsigned long long SizeOf(NSString *path) {
    NSArray *keys = @[NSURLIsRegularFileKey, NSURLFileSizeKey];
    NSDirectoryEnumerator *files = [NSFileManager.defaultManager enumeratorAtURL:[NSURL fileURLWithPath:path] includingPropertiesForKeys:keys options:0 errorHandler:^BOOL(NSURL *url, NSError *error) { return YES; }];
    unsigned long long total = 0;
    for (NSURL *url in files) {
        NSDictionary *values = [url resourceValuesForKeys:keys error:nil];
        if ([values[NSURLIsRegularFileKey] boolValue]) total += [values[NSURLFileSizeKey] unsignedLongLongValue];
    }
    return total;
}

static NSArray<NSString *> *Dirs(NSDictionary *a) { return [a[@"dirs"] isKindOfClass:NSArray.class] ? a[@"dirs"] : @[]; }

- (id)usage:(NSDictionary *)args {
    NSArray<NSString *> *dirs = Dirs(KRArgs(args));
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{
        NSMutableArray *sizes = [NSMutableArray array];
        for (NSString *dir in dirs) [sizes addObject:@(SizeOf(dir))];
        NSDictionary *disk = [[NSURL fileURLWithPath:NSHomeDirectory()] resourceValuesForKeys:@[NSURLVolumeAvailableCapacityForImportantUsageKey, NSURLVolumeTotalCapacityKey] error:nil];
        KRReply(cb, KROk(@{
            @"image": @(SDImageCache.sharedImageCache.totalDiskSize),
            @"web": @(SizeOf(WebCacheDir())),
            @"dirs": sizes,
            @"app": @(SizeOf(NSHomeDirectory())),
            @"free": disk[NSURLVolumeAvailableCapacityForImportantUsageKey] ?: @0,
            @"total": disk[NSURLVolumeTotalCapacityKey] ?: @0,
        }));
    });
    return nil;
}

- (id)clean:(NSDictionary *)args {
    NSDictionary *a = KRArgs(args);
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{
        NSFileManager *fm = NSFileManager.defaultManager;
        double limit = [a[@"olderThanMs"] doubleValue];
        NSDate *before = [NSDate dateWithTimeIntervalSinceNow:-limit / 1000];
        for (NSString *dir in Dirs(a)) {
            for (NSString *name in [fm contentsOfDirectoryAtPath:dir error:nil]) {
                NSString *path = [dir stringByAppendingPathComponent:name];
                NSDate *modified = [fm attributesOfItemAtPath:path error:nil].fileModificationDate;
                if (limit <= 0 || [modified compare:before] == NSOrderedAscending) [fm removeItemAtPath:path error:nil];
            }
        }
        dispatch_group_t group = dispatch_group_create();
        if ([a[@"image"] boolValue]) {
            dispatch_group_enter(group);
            dispatch_async(dispatch_get_main_queue(), ^{
                [SDImageCache.sharedImageCache clearMemory];
                [SDImageCache.sharedImageCache clearDiskOnCompletion:^{ dispatch_group_leave(group); }];
            });
        }
        if ([a[@"web"] boolValue]) {
            dispatch_group_enter(group);
            dispatch_async(dispatch_get_main_queue(), ^{
                // 只清缓存，不动网页的 Cookie 和本地存储
                NSSet *types = [NSSet setWithArray:@[WKWebsiteDataTypeDiskCache, WKWebsiteDataTypeMemoryCache, WKWebsiteDataTypeOfflineWebApplicationCache]];
                [WKWebsiteDataStore.defaultDataStore removeDataOfTypes:types modifiedSince:NSDate.distantPast completionHandler:^{ dispatch_group_leave(group); }];
            });
        }
        dispatch_group_notify(group, dispatch_get_main_queue(), ^{ KRReply(cb, KROk(nil)); });
    });
    return nil;
}

@end
