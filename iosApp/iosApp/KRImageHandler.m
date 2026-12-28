#import <UIKit/UIKit.h>
#import <OpenKuiklyIOSRender/KuiklyRenderBridge.h>
#import <Photos/Photos.h>
#import <SDWebImage/SDWebImage.h>

/// 图片加载（共享层 AppImage 的 iOS 落地）：SDWebImage，自带内存 / 磁盘缓存。
/// 必须注册：没有处理器时 Kuikly 的 KRImageView 会触发断言，Debug 包一显示图片就崩溃。
@interface KRImageHandler : NSObject <KuiklyRenderComponentExpandProtocol>
@end

/// 一张图解码后最多约 48 MB，与 Android 相同
static const double kMaxPixels = 12000000;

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
    if ([url.scheme isEqualToString:@"ph"]) {
        [self loadAsset:[loadURL substringFromIndex:5] params:imageParams complete:^(UIImage *image) { if (completeBlock) completeBlock(image, nil, url); }];
        return YES;
    }
    if (!url) {
        // url 为 nil 表示取消加载；仍要回调，Kuikly 靠它维护加载计数
        if (completeBlock) completeBlock(nil, nil, nil);
        return YES;
    }
    [[SDWebImageManager sharedManager] loadImageWithURL:url
                                                options:SDWebImageAvoidAutoSetImage | SDWebImageRetryFailed
                                                context:[self decodeContextFor:url params:imageParams]
                                               progress:nil
                                              completed:^(UIImage *image, NSData *data, NSError *error, SDImageCacheType cacheType, BOOL finished, NSURL *imageURL) {
        if (finished && completeBlock) completeBlock(image, error, url);
    }];
    return YES;
}

/// 相册里的照片或视频画面（KRAlbumReader 给的 `ph://` 地址）。系统按需要的大小给，自带缓存
- (void)loadAsset:(NSString *)identifier params:(NSDictionary *)params complete:(void (^)(UIImage *))complete {
    PHAsset *asset = [PHAsset fetchAssetsWithLocalIdentifiers:@[identifier] options:nil].firstObject;
    if (!asset) { complete(nil); return; }
    double zoom = MAX([params[@"zoom"] doubleValue], 1);
    double scale = UIScreen.mainScreen.scale;
    double width = [params[@"width"] doubleValue] * zoom * scale;
    double height = [params[@"height"] doubleValue] * zoom * scale;
    double limit = sqrt(kMaxPixels);
    PHImageRequestOptions *options = [PHImageRequestOptions new];
    // 只回调一次，不先给模糊的
    options.deliveryMode = PHImageRequestOptionsDeliveryModeHighQualityFormat;
    options.resizeMode = PHImageRequestOptionsResizeModeFast;
    options.networkAccessAllowed = YES;
    CGSize size = width > 0 && height > 0 ? CGSizeMake(MIN(width, limit), MIN(height, limit)) : CGSizeMake(limit, limit);
    [[PHImageManager defaultManager] requestImageForAsset:asset targetSize:size contentMode:width > 0 && height > 0 ? PHImageContentModeAspectFill : PHImageContentModeAspectFit options:options resultHandler:^(UIImage *image, NSDictionary *info) { complete(image); }];
}

/// 按控件大小解码，大图不占满内存。解码时才知道原图比例，所以给的是总像素上限而不是宽高：
/// 控件面积的 4 倍，裁剪铺满时原图比例和控件相差 4 倍以内都清楚；更长的长图会偏软
- (SDWebImageContext *)decodeContextFor:(NSURL *)url params:(NSDictionary *)params {
    double zoom = MAX([params[@"zoom"] doubleValue], 1);
    double width = [params[@"width"] doubleValue] * zoom;
    double height = [params[@"height"] doubleValue] * zoom;
    double pixels = kMaxPixels;
    // 动图的上限由所有帧平分，按控件大小算会糊，只受总上限限制
    BOOL animated = [url.pathExtension.lowercaseString isEqualToString:@"gif"];
    if (width > 0 && height > 0 && !animated) pixels = MIN(pixels, width * height * 4);
    return @{
        SDWebImageContextImageScaleDownLimitBytes: @((NSUInteger)pixels * 4),
        // 有总像素上限时 SDWebImage 不用这个尺寸解码，但会把它写进内存缓存的键：否则大图页会拿到列表里的小图
        SDWebImageContextImageThumbnailPixelSize: @(CGSizeMake(animated ? 0 : width, animated ? 0 : height)),
    };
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
