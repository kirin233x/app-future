#import "KRRouterHandler.h"
#import "KRPageStack.h"

@implementation KRRouterHandler

+ (void)load {
    [KRRouterModule registerRouterHandler:[self new]];
}

- (void)openPageWithName:(NSString *)pageName pageData:(NSDictionary *)pageData controller:(UIViewController *)controller {
    [[KRPageStack shared] navigate:@{@"op": @"push", @"page": pageName ?: @"", @"params": pageData ?: @{}}];
}

- (void)closePage:(UIViewController *)controller {
    [[KRPageStack shared] navigate:@{@"op": @"back"}];
}

@end
