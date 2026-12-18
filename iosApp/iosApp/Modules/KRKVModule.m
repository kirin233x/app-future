#import "KRKVModule.h"
#import <MMKV/MMKV.h>

/// 协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt），三端必须保持一致：
/// 参数 JSON `{id, key, type, value, default}`，返回值一律为 NSString。
@implementation KRKVModule

static NSDictionary *ParseArgs(NSDictionary *args) {
    id raw = args[KR_PARAM_KEY];
    if ([raw isKindOfClass:[NSDictionary class]]) return raw;
    if (![raw isKindOfClass:[NSString class]] || [raw length] == 0) return @{};
    NSData *data = [(NSString *)raw dataUsingEncoding:NSUTF8StringEncoding];
    id obj = [NSJSONSerialization JSONObjectWithData:data options:0 error:nil];
    return [obj isKindOfClass:[NSDictionary class]] ? obj : @{};
}

static NSString *Str(id v) {
    if (!v || v == [NSNull null]) return @"";
    return [v isKindOfClass:[NSString class]] ? v : [v description];
}

static MMKV *KV(NSDictionary *p) {
    NSString *mid = Str(p[@"id"]);
    return mid.length ? [MMKV mmkvWithID:mid] : [MMKV defaultMMKV];
}

- (id)get:(NSDictionary *)args {
    NSDictionary *p = ParseArgs(args);
    MMKV *kv = KV(p);
    NSString *key = Str(p[@"key"]);
    NSString *type = Str(p[@"type"]);
    NSString *def = Str(p[@"default"]);
    if ([type isEqualToString:@"string"]) {
        return [kv getStringForKey:key defaultValue:def] ?: def;
    } else if ([type isEqualToString:@"int"]) {
        return [@([kv getInt32ForKey:key defaultValue:(int32_t)def.intValue]) stringValue];
    } else if ([type isEqualToString:@"long"]) {
        return [@([kv getInt64ForKey:key defaultValue:def.longLongValue]) stringValue];
    } else if ([type isEqualToString:@"bool"]) {
        return [kv getBoolForKey:key defaultValue:[def isEqualToString:@"1"]] ? @"1" : @"0";
    } else if ([type isEqualToString:@"double"]) {
        return [@([kv getDoubleForKey:key defaultValue:def.doubleValue]) stringValue];
    }
    return def;
}

- (id)put:(NSDictionary *)args {
    NSDictionary *p = ParseArgs(args);
    MMKV *kv = KV(p);
    NSString *key = Str(p[@"key"]);
    NSString *type = Str(p[@"type"]);
    NSString *value = Str(p[@"value"]);
    if ([type isEqualToString:@"string"]) {
        [kv setString:value forKey:key];
    } else if ([type isEqualToString:@"int"]) {
        [kv setInt32:(int32_t)value.intValue forKey:key];
    } else if ([type isEqualToString:@"long"]) {
        [kv setInt64:value.longLongValue forKey:key];
    } else if ([type isEqualToString:@"bool"]) {
        [kv setBool:[value isEqualToString:@"1"] forKey:key];
    } else if ([type isEqualToString:@"double"]) {
        [kv setDouble:value.doubleValue forKey:key];
    }
    return @"";
}

- (id)contains:(NSDictionary *)args {
    NSDictionary *p = ParseArgs(args);
    return [KV(p) containsKey:Str(p[@"key"])] ? @"1" : @"0";
}

- (id)remove:(NSDictionary *)args {
    NSDictionary *p = ParseArgs(args);
    [KV(p) removeValueForKey:Str(p[@"key"])];
    return @"";
}

- (id)keys:(NSDictionary *)args {
    NSArray *keys = [KV(ParseArgs(args)) allKeys] ?: @[];
    NSData *data = [NSJSONSerialization dataWithJSONObject:keys options:0 error:nil];
    return data ? [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding] : @"[]";
}

- (id)clear:(NSDictionary *)args {
    [KV(ParseArgs(args)) clearAll];
    return @"";
}

@end
