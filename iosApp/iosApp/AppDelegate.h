#import <UIKit/UIKit.h>

@interface AppDelegate : UIResponder <UIApplicationDelegate>
/// 由 SceneDelegate 写入；很多三方 SDK 仍从这里取窗口
@property (nonatomic, strong) UIWindow *window;
@end
