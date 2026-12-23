#import <UIKit/UIKit.h>

/// 窗口与外部链接入口（Info.plist 的 UIApplicationSceneManifest 指向它）
@interface SceneDelegate : UIResponder <UIWindowSceneDelegate>
@property (nonatomic, strong) UIWindow *window;
@end
