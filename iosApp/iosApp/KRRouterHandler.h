#import <Foundation/Foundation.h>
#import <OpenKuiklyIOSRender/KRRouterModule.h>

NS_ASSUME_NONNULL_BEGIN

/// Kuikly 自带 RouterModule 的落地。业务不直接用它（统一走 Router），这里转给 KRPageStack，保证栈记录完整
@interface KRRouterHandler : NSObject <KRRouterProtocol>
@end

NS_ASSUME_NONNULL_END
