#import "KRDatabaseModule.h"
#import "KRModuleSupport.h"
@import SQLite3; // 模块方式引入会自动链接 libsqlite3

/// 系统 SQLite。所有操作在一个串行队列上按到达顺序执行
@implementation KRDatabaseModule

static dispatch_queue_t Queue(void) {
    static dispatch_queue_t queue;
    static dispatch_once_t once;
    dispatch_once(&once, ^{ queue = dispatch_queue_create("carai.database", DISPATCH_QUEUE_SERIAL); });
    return queue;
}

/// 只在 Queue() 上调用
static sqlite3 *OpenDatabase(NSString *name, NSString **error) {
    static NSMutableDictionary<NSString *, NSValue *> *opened;
    if (!opened) opened = [NSMutableDictionary dictionary];
    if (opened[name]) return opened[name].pointerValue;
    if ([name rangeOfString:@"^[A-Za-z0-9_-]+$" options:NSRegularExpressionSearch].location == NSNotFound) {
        *error = @"invalid database name";
        return NULL;
    }
    NSString *dir = [NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, YES).firstObject stringByAppendingPathComponent:@"databases"];
    [[NSFileManager defaultManager] createDirectoryAtPath:dir withIntermediateDirectories:YES attributes:nil error:nil];
    sqlite3 *db = NULL;
    NSString *path = [dir stringByAppendingPathComponent:[name stringByAppendingString:@".db"]];
    if (sqlite3_open_v2(path.UTF8String, &db, SQLITE_OPEN_READWRITE | SQLITE_OPEN_CREATE, NULL) != SQLITE_OK) {
        *error = @(sqlite3_errmsg(db));
        sqlite3_close(db);
        return NULL;
    }
    sqlite3_exec(db, "PRAGMA journal_mode=WAL", NULL, NULL, NULL);
    opened[name] = [NSValue valueWithPointer:db];
    return db;
}

/// 执行一条语句；rows 非空时收集结果
static BOOL Run(sqlite3 *db, NSString *sql, NSArray *args, NSMutableArray *rows, NSString **error) {
    sqlite3_stmt *stmt = NULL;
    if (sqlite3_prepare_v2(db, sql.UTF8String, -1, &stmt, NULL) != SQLITE_OK) {
        *error = @(sqlite3_errmsg(db));
        return NO;
    }
    for (NSUInteger i = 0; i < args.count; i++) {
        id v = args[i];
        int index = (int)i + 1;
        if (v == [NSNull null]) sqlite3_bind_null(stmt, index);
        else if ([v isKindOfClass:[NSNumber class]]) {
            if (CFNumberIsFloatType((__bridge CFNumberRef)v)) sqlite3_bind_double(stmt, index, [v doubleValue]);
            else sqlite3_bind_int64(stmt, index, [v longLongValue]);
        } else sqlite3_bind_text(stmt, index, KRStr(v).UTF8String, -1, SQLITE_TRANSIENT);
    }
    int code;
    while ((code = sqlite3_step(stmt)) == SQLITE_ROW) {
        if (!rows) continue;
        NSMutableDictionary *row = [NSMutableDictionary dictionary];
        for (int i = 0; i < sqlite3_column_count(stmt); i++) {
            id value = [NSNull null];
            switch (sqlite3_column_type(stmt, i)) {
                case SQLITE_INTEGER: value = @(sqlite3_column_int64(stmt, i)); break;
                case SQLITE_FLOAT: value = @(sqlite3_column_double(stmt, i)); break;
                case SQLITE_TEXT: value = [NSString stringWithUTF8String:(const char *)sqlite3_column_text(stmt, i)] ?: @""; break;
                default: break;
            }
            row[@(sqlite3_column_name(stmt, i))] = value;
        }
        [rows addObject:row];
    }
    if (code != SQLITE_DONE) *error = @(sqlite3_errmsg(db));
    sqlite3_finalize(stmt);
    return code == SQLITE_DONE;
}

static NSArray *Args(NSDictionary *statement) {
    return [statement[@"args"] isKindOfClass:[NSArray class]] ? statement[@"args"] : @[];
}

- (id)query:(NSDictionary *)args {
    NSDictionary *a = KRArgs(args);
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(Queue(), ^{
        NSString *error = nil;
        NSMutableArray *rows = [NSMutableArray array];
        sqlite3 *db = OpenDatabase(KRStr(a[@"db"]), &error);
        BOOL ok = db && Run(db, KRStr(a[@"sql"]), Args(a), rows, &error);
        KRReply(cb, ok ? KROk(@{@"rows": rows}) : KRFail(@"sql", error));
    });
    return nil;
}

- (id)batch:(NSDictionary *)args {
    NSDictionary *a = KRArgs(args);
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(Queue(), ^{
        NSString *error = nil;
        sqlite3 *db = OpenDatabase(KRStr(a[@"db"]), &error);
        BOOL ok = db && Run(db, @"BEGIN IMMEDIATE", @[], nil, &error);
        if (ok) {
            for (NSDictionary *s in a[@"statements"]) {
                ok = Run(db, KRStr(s[@"sql"]), Args(s), nil, &error);
                if (!ok) break;
            }
            ok = ok && Run(db, @"COMMIT", @[], nil, &error);
            NSString *ignored = nil;
            if (!ok) Run(db, @"ROLLBACK", @[], nil, &ignored);
        }
        KRReply(cb, ok ? KROk(nil) : KRFail(@"sql", error));
    });
    return nil;
}

@end
