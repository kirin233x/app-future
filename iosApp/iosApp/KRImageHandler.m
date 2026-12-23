#import <UIKit/UIKit.h>
#import <OpenKuiklyIOSRender/KuiklyRenderBridge.h>
#import <SDWebImage/SDWebImage.h>

/// 图片加载（共享层 AppImage 的 iOS 落地）：SDWebImage，自带内存 / 磁盘缓存。
/// 必须注册：没有处理器时 Kuikly 的 KRImageView 会触发断言，Debug 包一显示图片就崩溃。
@interface KRImageHandler : NSObject <KuiklyRenderComponentExpandProtocol>
@end

@implementation KRImageHandler

+ (void)load {
    [KuiklyRenderBridge registerComponentExpandHandler:[self new]];
}

/// 协议的必选方法；实现了下面带 complete 的版本后，Kuikly 不会再调用它
- (BOOL)hr_setImageWithUrl:(NSString *)url forImageView:(UIImageView *)imageView {
    [imageView sd_setImageWithURL:[self URLFromString:url]];
    return YES;
}

/// 只负责取图，由 Kuikly 校验 src 一致后再设置，避免列表复用时图片错位
- (BOOL)hr_setImageWithUrl:(NSString *)loadURL imageParams:(NSDictionary *)imageParams complete:(ImageCompletionBlock)completeBlock {
    NSURL *url = [self URLFromString:loadURL];
    if (!url) {
        // url 为 nil 表示取消加载；仍要回调，Kuikly 靠它维护加载计数
        if (completeBlock) completeBlock(nil, nil, nil);
        return YES;
    }
    [[SDWebImageManager sharedManager] loadImageWithURL:url
                                                options:SDWebImageAvoidAutoSetImage | SDWebImageRetryFailed
                                               progress:nil
                                              completed:^(UIImage *image, NSData *data, NSError *error, SDImageCacheType cacheType, BOOL finished, NSURL *imageURL) {
        if (finished && completeBlock) completeBlock(image, error, url);
    }];
    return YES;
}

- (NSURL *)URLFromString:(NSString *)string {
    if (string.length == 0) return nil;
    NSURL *url = [NSURL URLWithString:string];
    if (url) return url;
    // 本地路径含空格 / 中文时 URLWithString 返回 nil
    if ([string hasPrefix:@"file://"]) return [NSURL fileURLWithPath:[string substringFromIndex:7]];
    return [NSURL URLWithString:[string stringByAddingPercentEncodingWithAllowedCharacters:[NSCharacterSet URLFragmentAllowedCharacterSet]]];
}

@end
