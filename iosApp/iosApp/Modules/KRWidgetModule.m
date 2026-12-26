#import "KRWidgetModule.h"
#import "KRModuleSupport.h"
#import "iosApp-Swift.h"

/// 桌面小组件 Module（只发不收）。内容写进 App Group，小组件（CarWidget）在自己的进程里读
@implementation KRWidgetModule

- (id)update:(NSDictionary *)args {
    NSDictionary *content = KRArgs(args);
    [KRWidgetCenter save:KRJSONString(content) id:KRStr(content[@"id"])];
    return nil;
}

@end
