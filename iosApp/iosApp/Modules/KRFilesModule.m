#import "KRFilesModule.h"
#import "KRModuleSupport.h"

/// 沙盒文件 Module（同步，NSFileManager）
@implementation KRFilesModule

static NSString *PathOf(NSDictionary *args) { return KRStr(KRArgs(args)[@"path"]); }

- (id)cacheDir:(NSDictionary *)args {
    return NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, YES).firstObject ?: @"";
}

- (id)filesDir:(NSDictionary *)args {
    return NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, YES).firstObject ?: @"";
}

- (id)exists:(NSDictionary *)args {
    return [[NSFileManager defaultManager] fileExistsAtPath:PathOf(args)] ? @"1" : @"0";
}

- (id)readText:(NSDictionary *)args {
    return [NSString stringWithContentsOfFile:PathOf(args) encoding:NSUTF8StringEncoding error:nil] ?: @"";
}

- (id)writeText:(NSDictionary *)args {
    NSDictionary *p = KRArgs(args);
    NSString *path = KRStr(p[@"path"]);
    NSData *data = [KRStr(p[@"text"]) dataUsingEncoding:NSUTF8StringEncoding];
    NSFileManager *fm = [NSFileManager defaultManager];
    [fm createDirectoryAtPath:[path stringByDeletingLastPathComponent] withIntermediateDirectories:YES attributes:nil error:nil];
    if ([p[@"append"] boolValue] && [fm fileExistsAtPath:path]) {
        NSFileHandle *h = [NSFileHandle fileHandleForWritingAtPath:path];
        if (!h) return @"0";
        [h seekToEndOfFile];
        [h writeData:data];
        [h closeFile];
        return @"1";
    }
    return [data writeToFile:path atomically:YES] ? @"1" : @"0";
}

- (id)delete:(NSDictionary *)args {
    return [[NSFileManager defaultManager] removeItemAtPath:PathOf(args) error:nil] ? @"1" : @"0";
}

- (id)move:(NSDictionary *)args {
    NSString *to = KRStr(KRArgs(args)[@"to"]);
    NSFileManager *fm = [NSFileManager defaultManager];
    if (![fm fileExistsAtPath:PathOf(args)]) return @"0";
    [fm createDirectoryAtPath:[to stringByDeletingLastPathComponent] withIntermediateDirectories:YES attributes:nil error:nil];
    [fm removeItemAtPath:to error:nil];
    return [fm moveItemAtPath:PathOf(args) toPath:to error:nil] ? @"1" : @"0";
}

- (id)size:(NSDictionary *)args {
    NSDictionary *attr = [[NSFileManager defaultManager] attributesOfItemAtPath:PathOf(args) error:nil];
    return attr ? [@([attr fileSize]) stringValue] : @"-1";
}

- (id)list:(NSDictionary *)args {
    NSArray *items = [[NSFileManager defaultManager] contentsOfDirectoryAtPath:PathOf(args) error:nil] ?: @[];
    return KRJSONString([items sortedArrayUsingSelector:@selector(compare:)]);
}

- (id)mkdirs:(NSDictionary *)args {
    return [[NSFileManager defaultManager] createDirectoryAtPath:PathOf(args) withIntermediateDirectories:YES attributes:nil error:nil] ? @"1" : @"0";
}

@end
