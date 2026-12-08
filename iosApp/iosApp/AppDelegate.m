#import "AppDelegate.h"
#import "KuiklyRenderViewController.h"

@implementation AppDelegate

/// 读取 LLM 配置：iosApp/iosApp/LLMConfig.plist（不入库，构建时由 Run Script 拷进 App 包；不存在时为离线模式）
static NSDictionary *LoadLLMConfig(void) {
    NSString *path = [[NSBundle mainBundle] pathForResource:@"LLMConfig" ofType:@"plist"];
    NSDictionary *conf = path ? [NSDictionary dictionaryWithContentsOfFile:path] : nil;
    return conf ?: @{};
}

- (BOOL)application:(UIApplication *)application didFinishLaunchingWithOptions:(NSDictionary *)launchOptions {
    NSDictionary *llm = LoadLLMConfig();
    // key 与 Android 侧 KuiklyRenderActivity 传给 GenUiPage 的 pageData 一致
    NSDictionary *pageData = @{
        @"llmBaseUrl": llm[@"baseUrl"] ?: @"",
        @"llmApiKey": llm[@"apiKey"] ?: @"",
        @"llmModel": llm[@"model"] ?: @"",
    };
    KuiklyRenderViewController *root = [[KuiklyRenderViewController alloc] initWithPageName:@"genui" pageData:pageData];
    UINavigationController *nav = [[UINavigationController alloc] initWithRootViewController:root];
    nav.navigationBarHidden = YES;

    self.window = [[UIWindow alloc] initWithFrame:[UIScreen mainScreen].bounds];
    self.window.rootViewController = nav;
    [self.window makeKeyAndVisible];
    return YES;
}

@end
