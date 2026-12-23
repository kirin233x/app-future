#import "KRAppWebView.h"
#import <WebKit/WebKit.h>

/// WKUserContentController 会强引用处理器，用弱代理避免网页视图泄漏
@interface KRWebMessageProxy : NSObject <WKScriptMessageHandler>
@property (nonatomic, weak) id<WKScriptMessageHandler> target;
@end

@implementation KRWebMessageProxy
- (void)userContentController:(WKUserContentController *)controller didReceiveScriptMessage:(WKScriptMessage *)message {
    [self.target userContentController:controller didReceiveScriptMessage:message];
}
@end

@interface KRAppWebView () <WKNavigationDelegate, WKUIDelegate, WKScriptMessageHandler>
@property (nonatomic, strong) KuiklyRenderCallback css_onProgress;
@property (nonatomic, strong) KuiklyRenderCallback css_onState;
@property (nonatomic, strong) KuiklyRenderCallback css_onError;
@property (nonatomic, strong) KuiklyRenderCallback css_onMessage;
@property (nonatomic, strong) KuiklyRenderCallback css_onOpenUrl;
@property (nonatomic, strong) NSNumber *css_allowHttp;
@end

static NSArray<NSString *> *KRWebObservedKeys(void) { return @[ @"estimatedProgress", @"title", @"URL", @"canGoBack", @"canGoForward", @"loading" ]; }

@implementation KRAppWebView {
    WKWebView *_web;
    NSArray<NSString *> *_hosts;
    NSInteger _loadToken;
    NSURL *_failedURL;
}
@synthesize hr_rootView;

- (instancetype)initWithFrame:(CGRect)frame {
    if (self = [super initWithFrame:frame]) {
        WKWebViewConfiguration *config = [WKWebViewConfiguration new];
        config.allowsInlineMediaPlayback = YES;
        NSString *js = @"window.CarAI={postMessage:function(s){window.webkit.messageHandlers.CarAI.postMessage(String(s))}};";
        [config.userContentController addUserScript:[[WKUserScript alloc] initWithSource:js injectionTime:WKUserScriptInjectionTimeAtDocumentStart forMainFrameOnly:YES]];
        KRWebMessageProxy *proxy = [KRWebMessageProxy new];
        proxy.target = self;
        [config.userContentController addScriptMessageHandler:proxy name:@"CarAI"];
        _web = [[WKWebView alloc] initWithFrame:self.bounds configuration:config];
        _web.navigationDelegate = self;
        _web.UIDelegate = self;
        _web.opaque = NO;
        _web.backgroundColor = UIColor.clearColor;
        // 安全区由 Kuikly 页面处理
        _web.scrollView.contentInsetAdjustmentBehavior = UIScrollViewContentInsetAdjustmentNever;
        for (NSString *key in KRWebObservedKeys()) [_web addObserver:self forKeyPath:key options:NSKeyValueObservingOptionNew context:nil];
        [self addSubview:_web];
    }
    return self;
}

- (void)dealloc {
    for (NSString *key in KRWebObservedKeys()) [_web removeObserver:self forKeyPath:key];
    [_web.configuration.userContentController removeScriptMessageHandlerForName:@"CarAI"];
    [_web stopLoading];
}

- (void)setFrame:(CGRect)frame {
    [super setFrame:frame];
    _web.frame = self.bounds;
}

#pragma mark - KuiklyRenderViewExportProtocol

- (void)hrv_setPropWithKey:(NSString *)propKey propValue:(id)propValue {
    KUIKLY_SET_CSS_COMMON_PROP;
}

- (void)hrv_callWithMethod:(NSString *)method params:(NSString *)params callback:(KuiklyRenderCallback)callback {
    KUIKLY_CALL_CSS_METHOD;
}

#pragma mark - 属性

- (void)setCss_allowedHosts:(NSString *)value {
    NSMutableArray *hosts = [NSMutableArray array];
    NSMutableCharacterSet *trim = [NSMutableCharacterSet whitespaceCharacterSet];
    [trim addCharactersInString:@"."];
    for (NSString *h in [value componentsSeparatedByString:@","]) {
        NSString *host = [h stringByTrimmingCharactersInSet:trim].lowercaseString;
        if (host.length) [hosts addObject:host];
    }
    _hosts = hosts;
}

- (void)setCss_url:(NSString *)value {
    if (!value.length) return;
    [self loadLater:^(WKWebView *web) {
        NSURL *url = [NSURL URLWithString:value] ?: [NSURL URLWithString:[value stringByAddingPercentEncodingWithAllowedCharacters:NSCharacterSet.URLFragmentAllowedCharacterSet]];
        if (url) [web loadRequest:[NSURLRequest requestWithURL:url]];
    }];
}

- (void)setCss_html:(NSString *)value {
    if (!value) return;
    [self loadLater:^(WKWebView *web) { [web loadHTMLString:value baseURL:nil]; }];
}

/// 等同一批属性都设置完再加载，保证规则与回调已经就绪
- (void)loadLater:(void (^)(WKWebView *))block {
    NSInteger token = ++_loadToken;
    __weak typeof(self) weakSelf = self;
    dispatch_async(dispatch_get_main_queue(), ^{
        __strong typeof(weakSelf) self = weakSelf;
        if (self && token == self->_loadToken) block(self->_web);
    });
}

#pragma mark - 方法

- (void)css_reload:(NSDictionary *)args {
    // 首次加载就失败时没有可刷新的页面，reload 不会有任何反应
    if (_web.URL) [_web reload];
    else if (_failedURL) [_web loadRequest:[NSURLRequest requestWithURL:_failedURL]];
}
- (void)css_stop:(NSDictionary *)args { [_web stopLoading]; }
- (void)css_goBack:(NSDictionary *)args { [_web goBack]; }
- (void)css_goForward:(NSDictionary *)args { [_web goForward]; }

- (void)css_evaluate:(NSDictionary *)args {
    KuiklyRenderCallback callback = args[KRC_CALLBACK_KEY];
    [_web evaluateJavaScript:args[KRC_PARAM_KEY] ?: @"" completionHandler:^(id result, NSError *error) {
        if (!callback) return;
        NSString *text = @"";
        if ([result isKindOfClass:[NSString class]]) {
            text = result;
        } else if (result && ![result isKindOfClass:[NSNull class]]) {
            NSData *data = [result isKindOfClass:[NSNumber class]] || [NSJSONSerialization isValidJSONObject:result]
                ? [NSJSONSerialization dataWithJSONObject:result options:NSJSONWritingFragmentsAllowed error:nil] : nil;
            text = data ? [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding] : [result description];
        }
        callback(@{@"result" : text ?: @""});
    }];
}

#pragma mark - 状态

- (void)observeValueForKeyPath:(NSString *)keyPath ofObject:(id)object change:(NSDictionary *)change context:(void *)context {
    if ([keyPath isEqualToString:@"estimatedProgress"]) {
        if (_css_onProgress) _css_onProgress(@{@"progress" : @(_web.estimatedProgress)});
    } else if (_css_onState) {
        NSString *title = _web.title ?: @"";
        _css_onState(@{
            @"url" : _web.URL.absoluteString ?: @"", @"title" : title,
            @"canGoBack" : @(_web.canGoBack), @"canGoForward" : @(_web.canGoForward), @"loading" : @(_web.loading),
        });
    }
}

- (BOOL)canLoad:(NSURL *)url {
    NSString *scheme = url.scheme.lowercaseString;
    if ([scheme isEqualToString:@"about"]) return YES;
    if (![scheme isEqualToString:@"https"] && !([scheme isEqualToString:@"http"] && _css_allowHttp.boolValue)) return NO;
    NSString *host = url.host.lowercaseString;
    if (!host.length) return NO;
    if (!_hosts.count) return YES;
    for (NSString *h in _hosts) {
        if ([host isEqualToString:h] || [host hasSuffix:[@"." stringByAppendingString:h]]) return YES;
    }
    return NO;
}

- (void)openURL:(NSURL *)url {
    if (_css_onOpenUrl && url) _css_onOpenUrl(@{@"url" : url.absoluteString ?: @""});
}

- (void)fail:(NSError *)error {
    // -999 主动取消；WebKit 102 是我们拦截了跳转，都不算失败
    if (error.code == NSURLErrorCancelled || ([error.domain isEqualToString:@"WebKitErrorDomain"] && error.code == 102)) return;
    NSURL *url = error.userInfo[NSURLErrorFailingURLErrorKey] ?: _web.URL;
    _failedURL = url;
    if (_css_onError) _css_onError(@{@"code" : @(error.code), @"message" : error.localizedDescription ?: @"", @"url" : url.absoluteString ?: @""});
}

#pragma mark - WKNavigationDelegate / WKUIDelegate

- (void)webView:(WKWebView *)webView decidePolicyForNavigationAction:(WKNavigationAction *)action decisionHandler:(void (^)(WKNavigationActionPolicy))decisionHandler {
    if ([self canLoad:action.request.URL]) {
        decisionHandler(WKNavigationActionPolicyAllow);
        return;
    }
    decisionHandler(WKNavigationActionPolicyCancel);
    // iframe 里的非网页链接不触发跳转，防止广告自动拉起 App
    if (!action.targetFrame || action.targetFrame.isMainFrame) [self openURL:action.request.URL];
}

- (void)webView:(WKWebView *)webView didFailProvisionalNavigation:(WKNavigation *)navigation withError:(NSError *)error { [self fail:error]; }
- (void)webView:(WKWebView *)webView didFailNavigation:(WKNavigation *)navigation withError:(NSError *)error { [self fail:error]; }

- (void)webViewWebContentProcessDidTerminate:(WKWebView *)webView {
    if (_css_onError) _css_onError(@{@"code" : @(-2), @"message" : @"网页已崩溃", @"url" : webView.URL.absoluteString ?: @""});
}

/// target=_blank / window.open：在当前网页里打开，不新建窗口
- (WKWebView *)webView:(WKWebView *)webView createWebViewWithConfiguration:(WKWebViewConfiguration *)configuration forNavigationAction:(WKNavigationAction *)action windowFeatures:(WKWindowFeatures *)windowFeatures {
    if ([self canLoad:action.request.URL]) [webView loadRequest:action.request];
    return nil;
}

#pragma mark - WKScriptMessageHandler

- (void)userContentController:(WKUserContentController *)controller didReceiveScriptMessage:(WKScriptMessage *)message {
    if (!_css_onMessage || ![message.body isKindOfClass:[NSString class]]) return;
    _css_onMessage(@{@"data" : message.body, @"url" : message.frameInfo.request.URL.absoluteString ?: @""});
}

@end
