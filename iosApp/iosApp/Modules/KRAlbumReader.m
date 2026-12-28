#import "KRAlbumReader.h"
#import "KRMediaModule.h"
#import "KRModuleSupport.h"
#import "KRSystemModule.h"
#import "KRVideoPicker.h"
#import <Photos/Photos.h>
#import <PhotosUI/PhotosUI.h>
#import <UIKit/UIKit.h>

static NSString *const kScheme = @"ph://";

@implementation KRAlbumReader

+ (dispatch_queue_t)queue {
    static dispatch_queue_t queue;
    static dispatch_once_t once;
    dispatch_once(&once, ^{ queue = dispatch_queue_create("carai.album", DISPATCH_QUEUE_SERIAL); });
    return queue;
}

+ (BOOL)allowed {
    PHAuthorizationStatus s = [PHPhotoLibrary authorizationStatusForAccessLevel:PHAccessLevelReadWrite];
    return s == PHAuthorizationStatusAuthorized || s == PHAuthorizationStatusLimited;
}

/// 新的在前
+ (PHFetchOptions *)optionsFor:(NSString *)kinds {
    PHFetchOptions *options = [PHFetchOptions new];
    options.sortDescriptors = @[[NSSortDescriptor sortDescriptorWithKey:@"creationDate" ascending:NO]];
    if ([kinds isEqualToString:@"image"]) options.predicate = [NSPredicate predicateWithFormat:@"mediaType == %d", PHAssetMediaTypeImage];
    else if ([kinds isEqualToString:@"video"]) options.predicate = [NSPredicate predicateWithFormat:@"mediaType == %d", PHAssetMediaTypeVideo];
    else options.predicate = [NSPredicate predicateWithFormat:@"mediaType == %d OR mediaType == %d", PHAssetMediaTypeImage, PHAssetMediaTypeVideo];
    return options;
}

+ (NSString *)uriOf:(PHAsset *)asset {
    return asset ? [kScheme stringByAppendingString:asset.localIdentifier] : @"";
}

+ (void)albums:(NSDictionary *)a callback:(KuiklyRenderCallback)callback {
    NSString *kinds = KRStr(a[@"kinds"]);
    dispatch_async([self queue], ^{
        if (![self allowed]) { KRReply(callback, KRFail(@"denied", @"没有相册权限")); return; }
        PHFetchOptions *options = [self optionsFor:kinds];
        PHFetchResult<PHAsset *> *all = [PHAsset fetchAssetsWithOptions:options];
        NSMutableArray *albums = [NSMutableArray arrayWithObject:@{@"id": @"", @"name": @"", @"count": @(all.count), @"cover": [self uriOf:all.firstObject]}];
        void (^collect)(PHFetchResult<PHAssetCollection *> *) = ^(PHFetchResult<PHAssetCollection *> *collections) {
            [collections enumerateObjectsUsingBlock:^(PHAssetCollection *c, NSUInteger idx, BOOL *stop) {
                // 「最近项目」就是全部；「已隐藏」用户不想让人看到
                if (c.assetCollectionSubtype == PHAssetCollectionSubtypeSmartAlbumUserLibrary || c.assetCollectionSubtype == PHAssetCollectionSubtypeSmartAlbumAllHidden) return;
                PHFetchResult<PHAsset *> *assets = [PHAsset fetchAssetsInAssetCollection:c options:options];
                if (assets.count == 0) return;
                [albums addObject:@{@"id": c.localIdentifier, @"name": c.localizedTitle ?: @"", @"count": @(assets.count), @"cover": [self uriOf:assets.firstObject]}];
            }];
        };
        collect([PHAssetCollection fetchAssetCollectionsWithType:PHAssetCollectionTypeSmartAlbum subtype:PHAssetCollectionSubtypeAny options:nil]);
        collect([PHAssetCollection fetchAssetCollectionsWithType:PHAssetCollectionTypeAlbum subtype:PHAssetCollectionSubtypeAny options:nil]);
        BOOL limited = [PHPhotoLibrary authorizationStatusForAccessLevel:PHAccessLevelReadWrite] == PHAuthorizationStatusLimited;
        KRReply(callback, KROk(@{@"albums": albums, @"limited": @(limited)}));
    });
}

+ (void)items:(NSDictionary *)a callback:(KuiklyRenderCallback)callback {
    NSString *kinds = KRStr(a[@"kinds"]);
    NSString *album = KRStr(a[@"album"]);
    NSUInteger offset = [a[@"offset"] unsignedIntegerValue];
    NSUInteger limit = [a[@"limit"] unsignedIntegerValue];
    dispatch_async([self queue], ^{
        if (![self allowed]) { KRReply(callback, KRFail(@"denied", @"没有相册权限")); return; }
        PHFetchOptions *options = [self optionsFor:kinds];
        PHFetchResult<PHAsset *> *assets;
        if (album.length == 0) {
            assets = [PHAsset fetchAssetsWithOptions:options];
        } else {
            PHAssetCollection *c = [PHAssetCollection fetchAssetCollectionsWithLocalIdentifiers:@[album] options:nil].firstObject;
            assets = c ? [PHAsset fetchAssetsInAssetCollection:c options:options] : nil;
        }
        NSMutableArray *items = [NSMutableArray array];
        for (NSUInteger i = offset; i < MIN(offset + limit, assets.count); i++) {
            PHAsset *asset = assets[i];
            BOOL video = asset.mediaType == PHAssetMediaTypeVideo;
            NSString *uri = [self uriOf:asset];
            // 文件大小没有公开的接口能直接取到，导出时再检查
            [items addObject:@{@"id": uri, @"uri": uri, @"video": @(video), @"durationMs": @(video ? (long long)(asset.duration * 1000) : 0), @"size": @0}];
        }
        KRReply(callback, KROk(@{@"items": items}));
    });
}

+ (void)exportItem:(NSDictionary *)a callback:(KuiklyRenderCallback)callback {
    NSString *uri = KRStr(a[@"id"]);
    NSInteger maxSide = [a[@"maxSide"] integerValue] ?: 1920;
    CGFloat quality = MIN(MAX([a[@"quality"] doubleValue] ?: 80, 1), 100) / 100.0;
    unsigned long long maxBytes = [a[@"maxBytes"] unsignedLongLongValue] ?: ULLONG_MAX;
    NSString *identifier = [uri hasPrefix:kScheme] ? [uri substringFromIndex:kScheme.length] : @"";
    PHAsset *asset = identifier.length ? [PHAsset fetchAssetsWithLocalIdentifiers:@[identifier] options:nil].firstObject : nil;
    if (!asset) { KRReply(callback, KRFail(@"io", @"已经不在相册里了")); return; }
    if (asset.mediaType == PHAssetMediaTypeVideo) [self exportVideo:asset maxBytes:maxBytes callback:callback];
    else [self exportImage:asset maxSide:maxSide quality:quality callback:callback];
}

+ (void)exportImage:(PHAsset *)asset maxSide:(NSInteger)maxSide quality:(CGFloat)quality callback:(KuiklyRenderCallback)callback {
    PHImageRequestOptions *options = [PHImageRequestOptions new];
    options.deliveryMode = PHImageRequestOptionsDeliveryModeHighQualityFormat;
    options.resizeMode = PHImageRequestOptionsResizeModeExact;
    options.networkAccessAllowed = YES;
    CGFloat side = MIN(maxSide, MAX(asset.pixelWidth, asset.pixelHeight));
    [[PHImageManager defaultManager] requestImageForAsset:asset targetSize:CGSizeMake(side, side) contentMode:PHImageContentModeAspectFit options:options resultHandler:^(UIImage *image, NSDictionary *info) {
        dispatch_async([self queue], ^{
            NSDictionary *saved = image ? [KRMediaModule saveImage:image maxSide:maxSide quality:quality index:0] : nil;
            KRReply(callback, saved ? KROk(saved) : KRFail(@"io", @"读取图片失败"));
        });
    }];
}

+ (void)exportVideo:(PHAsset *)asset maxBytes:(unsigned long long)maxBytes callback:(KuiklyRenderCallback)callback {
    PHAssetResource *original = nil, *edited = nil;
    for (PHAssetResource *r in [PHAssetResource assetResourcesForAsset:asset]) {
        if (r.type == PHAssetResourceTypeVideo) original = r;
        if (r.type == PHAssetResourceTypeFullSizeVideo) edited = r;
    }
    // 剪辑过的取剪辑后的
    PHAssetResource *resource = edited ?: original;
    if (!resource) { KRReply(callback, KRFail(@"io", @"读取视频失败")); return; }
    NSString *ext = resource.originalFilename.pathExtension.length ? resource.originalFilename.pathExtension : @"mov";
    NSURL *temp = [[NSURL fileURLWithPath:NSTemporaryDirectory()] URLByAppendingPathComponent:[NSString stringWithFormat:@"%@.%@", NSUUID.UUID.UUIDString, ext]];
    PHAssetResourceRequestOptions *options = [PHAssetResourceRequestOptions new];
    options.networkAccessAllowed = YES;
    [[PHAssetResourceManager defaultManager] writeDataForAssetResource:resource toFile:temp options:options completionHandler:^(NSError *error) {
        dispatch_async([self queue], ^{
            NSDictionary *saved = error ? nil : [KRVideoPicker saveVideo:temp maxBytes:maxBytes index:0];
            [NSFileManager.defaultManager removeItemAtURL:temp error:nil];
            if (!saved) KRReply(callback, KRFail(@"io", error.localizedDescription ?: @"读取视频失败"));
            else if (saved[@"tooLarge"]) KRReply(callback, KRFail(@"too_large", @"视频太大"));
            else KRReply(callback, KROk(saved));
        });
    }];
}

+ (void)chooseMore:(KuiklyRenderCallback)callback {
    dispatch_async(dispatch_get_main_queue(), ^{
        UIViewController *top = [KRSystemModule topController];
        if (!top) { KRReply(callback, KRFail(@"unavailable", @"页面未就绪")); return; }
        [[PHPhotoLibrary sharedPhotoLibrary] presentLimitedLibraryPickerFromViewController:top completionHandler:^(NSArray<NSString *> *added) {
            KRReply(callback, KROk(nil));
        }];
    });
}

@end
