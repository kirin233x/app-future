#import "KRVideoPicker.h"
#import "KRModuleSupport.h"
#import "KRSystemModule.h"
#import <AVFoundation/AVFoundation.h>
#import <PhotosUI/PhotosUI.h>
#import <UIKit/UIKit.h>

@interface KRVideoPicker () <PHPickerViewControllerDelegate, UIImagePickerControllerDelegate, UINavigationControllerDelegate>
@property (nonatomic, copy) KuiklyRenderCallback callback;
@property (nonatomic, assign) unsigned long long maxBytes;
@end

/// 持有代理直到回调结束
static NSMutableSet<KRVideoPicker *> *gPickers;
static NSString *const kMovie = @"public.movie";

@implementation KRVideoPicker

+ (void)pick:(NSDictionary *)a callback:(KuiklyRenderCallback)callback {
    KRVideoPicker *me = [KRVideoPicker new];
    me.callback = callback;
    me.maxBytes = [a[@"maxBytes"] unsignedLongLongValue] ?: ULLONG_MAX;
    BOOL camera = [KRStr(a[@"source"]) isEqualToString:@"camera"];
    dispatch_async(dispatch_get_main_queue(), ^{
        UIViewController *picker = nil;
        if (camera || !NSClassFromString(@"PHPickerViewController")) {
            UIImagePickerControllerSourceType source = camera ? UIImagePickerControllerSourceTypeCamera : UIImagePickerControllerSourceTypePhotoLibrary;
            if (![UIImagePickerController isSourceTypeAvailable:source]) {
                KRReply(callback, KRFail(@"unavailable", @"相机不可用"));
                return;
            }
            UIImagePickerController *c = [UIImagePickerController new];
            c.sourceType = source;
            c.mediaTypes = @[kMovie];
            c.videoQuality = UIImagePickerControllerQualityTypeHigh;
            if (camera) c.videoMaximumDuration = [a[@"maxSeconds"] doubleValue] ?: 60;
            c.delegate = me;
            picker = c;
        } else if (@available(iOS 14, *)) {
            PHPickerConfiguration *config = [PHPickerConfiguration new];
            config.filter = [PHPickerFilter videosFilter];
            config.selectionLimit = MIN(MAX([a[@"maxCount"] integerValue], 1), 9);
            PHPickerViewController *c = [[PHPickerViewController alloc] initWithConfiguration:config];
            c.delegate = me;
            picker = c;
        }
        if (!gPickers) gPickers = [NSMutableSet set];
        [gPickers addObject:me];
        [[KRSystemModule topController] presentViewController:picker animated:YES completion:nil];
    });
}

- (void)finish:(NSDictionary *)result {
    KRReply(self.callback, result);
    dispatch_async(dispatch_get_main_queue(), ^{ [gPickers removeObject:self]; });
}

/// [source] 只在系统回调期间有效，必须同步复制
- (NSDictionary *)save:(NSURL *)source index:(NSUInteger)index {
    return [KRVideoPicker saveVideo:source maxBytes:self.maxBytes index:index];
}

+ (NSDictionary *)saveVideo:(NSURL *)source maxBytes:(unsigned long long)maxBytes index:(NSUInteger)index {
    NSFileManager *fm = NSFileManager.defaultManager;
    unsigned long long size = [fm attributesOfItemAtPath:source.path error:nil].fileSize;
    if (size == 0) return nil;
    if (size > maxBytes) return @{@"tooLarge": @YES};
    NSString *dir = [NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, YES).firstObject stringByAppendingPathComponent:@"picked"];
    [fm createDirectoryAtPath:dir withIntermediateDirectories:YES attributes:nil error:nil];
    NSString *base = [dir stringByAppendingPathComponent:[NSString stringWithFormat:@"video_%lld_%lu", (long long)([NSDate date].timeIntervalSince1970 * 1000), (unsigned long)index]];
    NSString *ext = source.pathExtension.length ? source.pathExtension.lowercaseString : @"mp4";
    NSString *path = [base stringByAppendingPathExtension:ext];
    if (![fm copyItemAtPath:source.path toPath:path error:nil]) return nil;

    AVURLAsset *asset = [AVURLAsset URLAssetWithURL:[NSURL fileURLWithPath:path] options:nil];
    AVAssetTrack *track = [asset tracksWithMediaType:AVMediaTypeVideo].firstObject;
    CGSize shown = CGSizeApplyAffineTransform(track.naturalSize, track.preferredTransform);
    AVAssetImageGenerator *generator = [AVAssetImageGenerator assetImageGeneratorWithAsset:asset];
    generator.appliesPreferredTrackTransform = YES;
    CGImageRef frame = [generator copyCGImageAtTime:kCMTimeZero actualTime:NULL error:nil];
    NSString *cover = @"";
    if (frame) {
        NSData *data = UIImageJPEGRepresentation([UIImage imageWithCGImage:frame], 0.8);
        CGImageRelease(frame);
        NSString *target = [base stringByAppendingPathExtension:@"jpg"];
        if ([data writeToFile:target atomically:YES]) cover = target;
    }
    return @{
        @"path": path, @"cover": cover, @"size": @(size),
        @"width": @((NSInteger)fabs(shown.width)), @"height": @((NSInteger)fabs(shown.height)),
        @"durationMs": @((long long)(CMTimeGetSeconds(asset.duration) * 1000)),
        @"mimeType": [ext isEqualToString:@"mov"] ? @"video/quicktime" : @"video/mp4",
    };
}

- (void)finishWith:(NSArray *)items {
    NSMutableArray *ok = [NSMutableArray array];
    BOOL tooLarge = NO;
    for (id item in items) {
        if (![item isKindOfClass:NSDictionary.class]) continue;
        if (item[@"tooLarge"]) tooLarge = YES;
        else [ok addObject:item];
    }
    if (tooLarge) {
        for (NSDictionary *item in ok) {
            [NSFileManager.defaultManager removeItemAtPath:item[@"path"] error:nil];
            [NSFileManager.defaultManager removeItemAtPath:item[@"cover"] error:nil];
        }
        [self finish:KRFail(@"too_large", @"视频太大")];
    } else {
        [self finish:ok.count ? KROk(@{@"videos": ok}) : KRFail(@"io", @"读取视频失败")];
    }
}

#pragma mark - 相册

- (void)picker:(PHPickerViewController *)picker didFinishPicking:(NSArray<PHPickerResult *> *)results API_AVAILABLE(ios(14)) {
    [picker dismissViewControllerAnimated:YES completion:nil];
    if (results.count == 0) { [self finish:KRFail(@"cancelled", @"已取消")]; return; }
    NSMutableArray *items = [NSMutableArray arrayWithCapacity:results.count];
    for (NSUInteger i = 0; i < results.count; i++) [items addObject:NSNull.null];
    dispatch_group_t group = dispatch_group_create();
    [results enumerateObjectsUsingBlock:^(PHPickerResult *r, NSUInteger idx, BOOL *stop) {
        dispatch_group_enter(group);
        [r.itemProvider loadFileRepresentationForTypeIdentifier:kMovie completionHandler:^(NSURL *url, NSError *error) {
            NSDictionary *saved = url ? [self save:url index:idx] : nil;
            if (saved) @synchronized (items) { items[idx] = saved; }
            dispatch_group_leave(group);
        }];
    }];
    dispatch_group_notify(group, dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{ [self finishWith:items]; });
}

#pragma mark - 相机

- (void)imagePickerController:(UIImagePickerController *)picker didFinishPickingMediaWithInfo:(NSDictionary<UIImagePickerControllerInfoKey, id> *)info {
    [picker dismissViewControllerAnimated:YES completion:nil];
    NSURL *url = info[UIImagePickerControllerMediaURL];
    dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{
        NSDictionary *saved = url ? [self save:url index:0] : nil;
        [self finishWith:saved ? @[saved] : @[]];
        if (url) [NSFileManager.defaultManager removeItemAtURL:url error:nil];
    });
}

- (void)imagePickerControllerDidCancel:(UIImagePickerController *)picker {
    [picker dismissViewControllerAnimated:YES completion:nil];
    [self finish:KRFail(@"cancelled", @"已取消")];
}

@end
