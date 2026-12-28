#import "KRMediaModule.h"
#import "KRAlbumReader.h"
#import "KRModuleSupport.h"
#import "KRSystemModule.h"
#import "KRVideoPicker.h"
#import <UIKit/UIKit.h>
#import <Photos/Photos.h>
#import <PhotosUI/PhotosUI.h>

/// 一次选图会话：持有代理直到回调结束
@interface KRMediaSession : NSObject <PHPickerViewControllerDelegate, UIImagePickerControllerDelegate, UINavigationControllerDelegate>
@property (nonatomic, copy) KuiklyRenderCallback callback;
@property (nonatomic, assign) NSInteger maxSide;
@property (nonatomic, assign) CGFloat quality;
@end

static NSMutableSet<KRMediaSession *> *gSessions;

@implementation KRMediaSession

- (void)finish:(NSDictionary *)result {
    KRReply(self.callback, result);
    dispatch_async(dispatch_get_main_queue(), ^{ [gSessions removeObject:self]; });
}

- (NSDictionary *)save:(UIImage *)image index:(NSInteger)index {
    return [KRMediaModule saveImage:image maxSide:self.maxSide quality:self.quality index:index];
}

#pragma mark - PHPicker（相册，无需相册权限）

- (void)picker:(PHPickerViewController *)picker didFinishPicking:(NSArray<PHPickerResult *> *)results API_AVAILABLE(ios(14)) {
    [picker dismissViewControllerAnimated:YES completion:nil];
    if (results.count == 0) { [self finish:KRFail(@"cancelled", @"已取消")]; return; }
    NSMutableArray *images = [NSMutableArray arrayWithCapacity:results.count];
    for (NSUInteger i = 0; i < results.count; i++) [images addObject:[NSNull null]];
    dispatch_group_t group = dispatch_group_create();
    [results enumerateObjectsUsingBlock:^(PHPickerResult *r, NSUInteger idx, BOOL *stop) {
        if (![r.itemProvider canLoadObjectOfClass:[UIImage class]]) return;
        dispatch_group_enter(group);
        [r.itemProvider loadObjectOfClass:[UIImage class] completionHandler:^(id<NSItemProviderReading> obj, NSError *error) {
            if ([obj isKindOfClass:[UIImage class]]) {
                NSDictionary *saved = [self save:(UIImage *)obj index:idx];
                if (saved) @synchronized (images) { images[idx] = saved; }
            }
            dispatch_group_leave(group);
        }];
    }];
    dispatch_group_notify(group, dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{
        NSMutableArray *ok = [NSMutableArray array];
        for (id item in images) if ([item isKindOfClass:[NSDictionary class]]) [ok addObject:item];
        [self finish:ok.count ? KROk(@{@"images": ok}) : KRFail(@"io", @"读取图片失败")];
    });
}

#pragma mark - 相机

- (void)imagePickerController:(UIImagePickerController *)picker didFinishPickingMediaWithInfo:(NSDictionary<UIImagePickerControllerInfoKey, id> *)info {
    [picker dismissViewControllerAnimated:YES completion:nil];
    UIImage *image = info[UIImagePickerControllerOriginalImage];
    dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{
        NSDictionary *saved = image ? [self save:image index:0] : nil;
        [self finish:saved ? KROk(@{@"images": @[saved]}) : KRFail(@"io", @"读取图片失败")];
    });
}

- (void)imagePickerControllerDidCancel:(UIImagePickerController *)picker {
    [picker dismissViewControllerAnimated:YES completion:nil];
    [self finish:KRFail(@"cancelled", @"已取消")];
}

@end

@implementation KRMediaModule

+ (NSDictionary *)saveImage:(UIImage *)image maxSide:(NSInteger)maxSide quality:(CGFloat)quality index:(NSInteger)index {
    CGSize size = image.size;
    CGFloat longSide = MAX(size.width, size.height);
    CGFloat scale = (maxSide > 0 && longSide > maxSide) ? maxSide / longSide : 1.0;
    CGSize target = CGSizeMake(floor(size.width * scale), floor(size.height * scale));
    UIGraphicsImageRendererFormat *format = [UIGraphicsImageRendererFormat defaultFormat];
    format.scale = 1;
    UIImage *drawn = [[[UIGraphicsImageRenderer alloc] initWithSize:target format:format] imageWithActions:^(UIGraphicsImageRendererContext *ctx) {
        [image drawInRect:CGRectMake(0, 0, target.width, target.height)];
    }];
    NSData *data = UIImageJPEGRepresentation(drawn, quality);
    if (!data) return nil;
    NSString *dir = [NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, YES).firstObject stringByAppendingPathComponent:@"picked"];
    [[NSFileManager defaultManager] createDirectoryAtPath:dir withIntermediateDirectories:YES attributes:nil error:nil];
    NSString *name = [NSString stringWithFormat:@"img_%lld_%ld.jpg", (long long)([NSDate date].timeIntervalSince1970 * 1000), (long)index];
    NSString *path = [dir stringByAppendingPathComponent:name];
    if (![data writeToFile:path atomically:YES]) return nil;
    return @{@"path": path, @"width": @((NSInteger)target.width), @"height": @((NSInteger)target.height),
             @"size": @(data.length), @"mimeType": @"image/jpeg"};
}

/// 只申请「仅添加」权限，看不到用户的其他照片
- (id)saveToAlbum:(NSDictionary *)args {
    NSURL *file = [NSURL fileURLWithPath:KRStr(KRArgs(args)[@"path"])];
    KuiklyRenderCallback cb = KRCallback(args);
    [PHPhotoLibrary requestAuthorizationForAccessLevel:PHAccessLevelAddOnly handler:^(PHAuthorizationStatus status) {
        if (status != PHAuthorizationStatusAuthorized && status != PHAuthorizationStatusLimited) {
            KRReply(cb, KRFail(@"denied", @"请在系统设置中允许添加照片"));
            return;
        }
        [[PHPhotoLibrary sharedPhotoLibrary] performChanges:^{
            [PHAssetChangeRequest creationRequestForAssetFromImageAtFileURL:file];
        } completionHandler:^(BOOL success, NSError *error) {
            KRReply(cb, success ? KROk(nil) : KRFail(@"io", error.localizedDescription ?: @"保存失败"));
        }];
    }];
    return nil;
}

- (id)albums:(NSDictionary *)args {
    [KRAlbumReader albums:KRArgs(args) callback:KRCallback(args)];
    return nil;
}

- (id)albumItems:(NSDictionary *)args {
    [KRAlbumReader items:KRArgs(args) callback:KRCallback(args)];
    return nil;
}

- (id)exportItem:(NSDictionary *)args {
    [KRAlbumReader exportItem:KRArgs(args) callback:KRCallback(args)];
    return nil;
}

- (id)chooseMore:(NSDictionary *)args {
    [KRAlbumReader chooseMore:KRCallback(args)];
    return nil;
}

- (id)pickVideos:(NSDictionary *)args {
    [KRVideoPicker pick:KRArgs(args) callback:KRCallback(args)];
    return nil;
}

- (id)pickImages:(NSDictionary *)args {
    NSDictionary *a = KRArgs(args);
    KRMediaSession *session = [KRMediaSession new];
    session.callback = KRCallback(args);
    session.maxSide = [a[@"maxSide"] integerValue] ?: 1920;
    session.quality = MIN(MAX([a[@"quality"] doubleValue] ?: 80, 1), 100) / 100.0;
    NSInteger maxCount = MIN(MAX([a[@"maxCount"] integerValue], 1), 9);
    BOOL camera = [KRStr(a[@"source"]) isEqualToString:@"camera"];

    dispatch_async(dispatch_get_main_queue(), ^{
        static dispatch_once_t once;
        dispatch_once(&once, ^{ gSessions = [NSMutableSet set]; });
        UIViewController *top = [KRSystemModule topController];
        if (camera) {
            if (![UIImagePickerController isSourceTypeAvailable:UIImagePickerControllerSourceTypeCamera]) {
                KRReply(session.callback, KRFail(@"unavailable", @"相机不可用"));
                return;
            }
            UIImagePickerController *picker = [UIImagePickerController new];
            picker.sourceType = UIImagePickerControllerSourceTypeCamera;
            picker.delegate = session;
            [gSessions addObject:session];
            [top presentViewController:picker animated:YES completion:nil];
        } else if (@available(iOS 14, *)) {
            PHPickerConfiguration *config = [PHPickerConfiguration new];
            config.filter = [PHPickerFilter imagesFilter];
            config.selectionLimit = maxCount;
            PHPickerViewController *picker = [[PHPickerViewController alloc] initWithConfiguration:config];
            picker.delegate = session;
            [gSessions addObject:session];
            [top presentViewController:picker animated:YES completion:nil];
        } else {
            UIImagePickerController *picker = [UIImagePickerController new];
            picker.sourceType = UIImagePickerControllerSourceTypePhotoLibrary;
            picker.delegate = session;
            [gSessions addObject:session];
            [top presentViewController:picker animated:YES completion:nil];
        }
    });
    return nil;
}

@end
