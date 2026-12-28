#import "KRSceneCanvas.h"
#import <ImageIO/ImageIO.h>

static const NSInteger kMaxSize = 4096;
static const NSInteger kMaxImage = 1024;

static CGRect KRSceneRect(NSArray<NSNumber *> *v, CGFloat size) {
    return CGRectMake(v[0].doubleValue * size, v[1].doubleValue * size, v[2].doubleValue * size, v[3].doubleValue * size);
}

@implementation KRSceneCanvas {
    // 拖动调整位置时每一帧都要重画，解码过的图留着
    NSCache<NSString *, UIImage *> *_images;
}

- (instancetype)init {
    if (self = [super init]) {
        _images = [NSCache new];
        _images.totalCostLimit = 24 * 1024 * 1024;
    }
    return self;
}

+ (UIColor *)color:(NSString *)hex {
    unsigned value = 0;
    [[NSScanner scannerWithString:[hex stringByReplacingOccurrencesOfString:@"#" withString:@""]] scanHexInt:&value];
    return [UIColor colorWithRed:((value >> 16) & 0xff) / 255.0 green:((value >> 8) & 0xff) / 255.0 blue:(value & 0xff) / 255.0 alpha:1];
}

- (NSData *)draw:(NSDictionary *)texture size:(uint32_t *)outSize {
    const NSInteger size = MIN(MAX([texture[@"size"] integerValue], 1), kMaxSize);
    NSMutableData *pixels = [NSMutableData dataWithLength:(NSUInteger)(size * size * 4)];
    CGColorSpaceRef space = CGColorSpaceCreateWithName(kCGColorSpaceSRGB);
    CGContextRef context = CGBitmapContextCreate(pixels.mutableBytes, (size_t)size, (size_t)size, 8, (size_t)size * 4, space, (CGBitmapInfo)kCGImageAlphaPremultipliedLast | kCGBitmapByteOrder32Big);
    CGColorSpaceRelease(space);
    if (!context) return nil;
    // 系统的原点在左下角，翻成左上角
    CGContextTranslateCTM(context, 0, size);
    CGContextScaleCTM(context, 1, -1);
    UIGraphicsPushContext(context);
    [[KRSceneCanvas color:texture[@"color"]] setFill];
    UIRectFill(CGRectMake(0, 0, size, size));
    for (NSDictionary *layer in texture[@"layers"]) {
        UIImage *image = [self load:layer[@"image"]];
        if (!image) continue;
        CGRect area = KRSceneRect(layer[@"area"], size);
        CGFloat scale = MAX(area.size.width / image.size.width, area.size.height / image.size.height) * [layer[@"scale"] doubleValue];
        CGContextSaveGState(context);
        CGContextClipToRect(context, KRSceneRect(layer[@"clip"], size));
        CGContextTranslateCTM(context, area.origin.x + area.size.width * [layer[@"x"] doubleValue], area.origin.y + area.size.height * [layer[@"y"] doubleValue]);
        CGContextRotateCTM(context, [layer[@"rotation"] doubleValue] * M_PI / 180);
        CGContextScaleCTM(context, scale, scale);
        [image drawInRect:CGRectMake(-image.size.width / 2, -image.size.height / 2, image.size.width, image.size.height)];
        CGContextRestoreGState(context);
    }
    UIGraphicsPopContext();
    CGContextRelease(context);
    *outSize = (uint32_t)size;
    return pixels;
}

/// 读不出来返回 nil，跳过这一张
- (UIImage *)load:(NSString *)source {
    UIImage *cached = [_images objectForKey:source];
    if (cached) return cached;
    NSData *data = nil;
    NSRange comma = [source rangeOfString:@"base64,"];
    if ([source hasPrefix:@"data:image"] && comma.location != NSNotFound) {
        data = [[NSData alloc] initWithBase64EncodedString:[source substringFromIndex:NSMaxRange(comma)] options:NSDataBase64DecodingIgnoreUnknownCharacters];
    } else {
        data = [NSData dataWithContentsOfFile:[source hasPrefix:@"file://"] ? [source substringFromIndex:7] : source options:NSDataReadingMappedIfSafe error:nil];
    }
    if (!data) return nil;
    CGImageSourceRef reader = CGImageSourceCreateWithData((__bridge CFDataRef)data, NULL);
    if (!reader) return nil;
    NSDictionary *options = @{
        (id)kCGImageSourceCreateThumbnailFromImageAlways : @YES,
        (id)kCGImageSourceCreateThumbnailWithTransform : @YES,
        (id)kCGImageSourceThumbnailMaxPixelSize : @(kMaxImage),
    };
    CGImageRef decoded = CGImageSourceCreateThumbnailAtIndex(reader, 0, (__bridge CFDictionaryRef)options);
    CFRelease(reader);
    if (!decoded) return nil;
    UIImage *image = [UIImage imageWithCGImage:decoded];
    NSUInteger cost = CGImageGetBytesPerRow(decoded) * CGImageGetHeight(decoded);
    CGImageRelease(decoded);
    [_images setObject:image forKey:source cost:cost];
    return image;
}

@end
