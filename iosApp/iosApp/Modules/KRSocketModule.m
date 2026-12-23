#import "KRSocketModule.h"
#import "KRModuleSupport.h"

/// 所有连接的进程级表：send / close 可能来自另一条通道的 Module 实例。只在主线程读写
@interface KRSocketCenter : NSObject <NSURLSessionWebSocketDelegate>
@property (nonatomic, strong) NSURLSession *session;
@property (nonatomic, strong) NSMutableDictionary<NSString *, NSURLSessionWebSocketTask *> *tasks;
@property (nonatomic, strong) NSMutableDictionary<NSString *, KuiklyRenderCallback> *callbacks;
@end

@implementation KRSocketCenter

+ (instancetype)shared {
    static KRSocketCenter *instance;
    static dispatch_once_t once;
    dispatch_once(&once, ^{
        instance = [KRSocketCenter new];
        instance.tasks = [NSMutableDictionary dictionary];
        instance.callbacks = [NSMutableDictionary dictionary];
        instance.session = [NSURLSession sessionWithConfiguration:[NSURLSessionConfiguration ephemeralSessionConfiguration]
                                                         delegate:instance delegateQueue:[NSOperationQueue mainQueue]];
    });
    return instance;
}

- (void)open:(NSString *)sid params:(NSDictionary *)a callback:(KuiklyRenderCallback)cb {
    NSURL *url = [NSURL URLWithString:KRStr(a[@"url"])];
    // 其他 scheme 会让 webSocketTaskWithRequest 抛异常
    if (![url.scheme isEqualToString:@"ws"] && ![url.scheme isEqualToString:@"wss"]) {
        KRReply(cb, @{@"event": @"error", @"message": @"invalid url"});
        return;
    }
    NSMutableURLRequest *request = [NSMutableURLRequest requestWithURL:url];
    NSDictionary *headers = [a[@"headers"] isKindOfClass:[NSDictionary class]] ? a[@"headers"] : @{};
    [headers enumerateKeysAndObjectsUsingBlock:^(id k, id v, BOOL *stop) { [request setValue:KRStr(v) forHTTPHeaderField:k]; }];
    NSURLSessionWebSocketTask *task = [self.session webSocketTaskWithRequest:request];
    task.taskDescription = sid;
    self.tasks[sid] = task;
    if (cb) self.callbacks[sid] = cb;
    [self receive:task];
    [task resume];
}

- (void)receive:(NSURLSessionWebSocketTask *)task {
    __weak typeof(self) weakSelf = self;
    [task receiveMessageWithCompletionHandler:^(NSURLSessionWebSocketMessage *message, NSError *error) {
        dispatch_async(dispatch_get_main_queue(), ^{
            __strong typeof(weakSelf) s = weakSelf;
            // 出错时 didClose / didComplete 会收尾，这里只停止接收
            if (!s || error || s.tasks[task.taskDescription] != task) return;
            if (message.type == NSURLSessionWebSocketMessageTypeString) {
                KRReply(s.callbacks[task.taskDescription], @{@"event": @"progress", @"type": @"text", @"text": message.string ?: @""});
            }
            [s receive:task];
        });
    }];
}

- (void)finish:(NSURLSessionTask *)task event:(NSDictionary *)event {
    NSString *sid = task.taskDescription;
    if (!sid || self.tasks[sid] != task) return;
    KuiklyRenderCallback cb = self.callbacks[sid];
    [self.tasks removeObjectForKey:sid];
    [self.callbacks removeObjectForKey:sid];
    KRReply(cb, event);
}

- (void)URLSession:(NSURLSession *)session webSocketTask:(NSURLSessionWebSocketTask *)task didOpenWithProtocol:(NSString *)protocol {
    if (self.tasks[task.taskDescription] == task) KRReply(self.callbacks[task.taskDescription], @{@"event": @"progress", @"type": @"open"});
}

- (void)URLSession:(NSURLSession *)session webSocketTask:(NSURLSessionWebSocketTask *)task didCloseWithCode:(NSURLSessionWebSocketCloseCode)code reason:(NSData *)reason {
    NSString *text = reason ? [[NSString alloc] initWithData:reason encoding:NSUTF8StringEncoding] : @"";
    [self finish:task event:@{@"event": @"complete", @"code": @(code), @"reason": text ?: @""}];
}

- (void)URLSession:(NSURLSession *)session task:(NSURLSessionTask *)task didCompleteWithError:(NSError *)error {
    [self finish:task event:@{@"event": @"error", @"message": error.localizedDescription ?: @"disconnected"}];
}

- (void)close:(NSString *)sid {
    NSURLSessionWebSocketTask *task = self.tasks[sid];
    [self.tasks removeObjectForKey:sid];
    [self.callbacks removeObjectForKey:sid];
    [task cancelWithCloseCode:NSURLSessionWebSocketCloseCodeNormalClosure reason:nil];
}

@end

/// 重连、心跳在共享层的 SocketClient，这里只管一条连接
@implementation KRSocketModule

- (id)open:(NSDictionary *)args {
    NSDictionary *a = KRArgs(args);
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(dispatch_get_main_queue(), ^{ [[KRSocketCenter shared] open:KRStr(a[@"id"]) params:a callback:cb]; });
    return nil;
}

- (id)send:(NSDictionary *)args {
    NSDictionary *a = KRArgs(args);
    dispatch_async(dispatch_get_main_queue(), ^{
        NSURLSessionWebSocketMessage *message = [[NSURLSessionWebSocketMessage alloc] initWithString:KRStr(a[@"text"])];
        [[KRSocketCenter shared].tasks[KRStr(a[@"id"])] sendMessage:message completionHandler:^(NSError *error) {}];
    });
    return nil;
}

- (id)close:(NSDictionary *)args {
    NSString *sid = KRStr(KRArgs(args)[@"id"]);
    dispatch_async(dispatch_get_main_queue(), ^{ [[KRSocketCenter shared] close:sid]; });
    return nil;
}

@end
