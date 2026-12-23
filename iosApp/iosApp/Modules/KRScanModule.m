#import "KRScanModule.h"
#import "KRModuleSupport.h"
#import "KRSystemModule.h"
#import <AVFoundation/AVFoundation.h>
#import <UIKit/UIKit.h>

/// 全屏扫码页：系统相机识别，扫到第一个结果就关闭
@interface KRScanViewController : UIViewController <AVCaptureMetadataOutputObjectsDelegate>
@property (nonatomic, copy) void (^onResult)(NSDictionary *result);
@end

@implementation KRScanViewController {
    AVCaptureSession *_session;
    AVCaptureDevice *_device;
    AVCaptureVideoPreviewLayer *_preview;
    dispatch_queue_t _queue;
    UIButton *_torch;
}

- (void)viewDidLoad {
    [super viewDidLoad];
    self.view.backgroundColor = UIColor.blackColor;
    _queue = dispatch_queue_create("carai.scan", DISPATCH_QUEUE_SERIAL);
    _device = [AVCaptureDevice defaultDeviceWithMediaType:AVMediaTypeVideo];
    AVCaptureDeviceInput *input = _device ? [AVCaptureDeviceInput deviceInputWithDevice:_device error:nil] : nil;
    _session = [AVCaptureSession new];
    AVCaptureMetadataOutput *output = [AVCaptureMetadataOutput new];
    if (input && [_session canAddInput:input] && [_session canAddOutput:output]) {
        [_session addInput:input];
        [_session addOutput:output];
        [output setMetadataObjectsDelegate:self queue:dispatch_get_main_queue()];
        // 可识别的类型要在加入 session 之后才查得到
        NSMutableArray *types = [NSMutableArray array];
        for (AVMetadataObjectType t in @[AVMetadataObjectTypeQRCode, AVMetadataObjectTypeCode128Code, AVMetadataObjectTypeCode39Code,
                                         AVMetadataObjectTypeEAN13Code, AVMetadataObjectTypeDataMatrixCode]) {
            if ([output.availableMetadataObjectTypes containsObject:t]) [types addObject:t];
        }
        output.metadataObjectTypes = types;
        _preview = [AVCaptureVideoPreviewLayer layerWithSession:_session];
        _preview.videoGravity = AVLayerVideoGravityResizeAspectFill;
        [self.view.layer addSublayer:_preview];
    }

    UILabel *hint = [UILabel new];
    hint.text = @"将二维码 / 条码放入画面中";
    hint.textColor = UIColor.whiteColor;
    hint.font = [UIFont systemFontOfSize:15];
    UIButton *close = [UIButton buttonWithType:UIButtonTypeSystem];
    [close setImage:[UIImage systemImageNamed:@"xmark"] forState:UIControlStateNormal];
    close.accessibilityLabel = @"关闭";
    [close addTarget:self action:@selector(cancel) forControlEvents:UIControlEventTouchUpInside];
    _torch = [UIButton buttonWithType:UIButtonTypeSystem];
    [_torch setImage:[UIImage systemImageNamed:@"flashlight.off.fill"] forState:UIControlStateNormal];
    _torch.accessibilityLabel = @"手电";
    _torch.hidden = !_device.hasTorch;
    [_torch addTarget:self action:@selector(toggleTorch) forControlEvents:UIControlEventTouchUpInside];
    UILayoutGuide *safe = self.view.safeAreaLayoutGuide;
    for (UIView *v in @[hint, close, _torch]) {
        v.tintColor = UIColor.whiteColor;
        v.translatesAutoresizingMaskIntoConstraints = NO;
        [self.view addSubview:v];
    }
    [NSLayoutConstraint activateConstraints:@[
        [close.topAnchor constraintEqualToAnchor:safe.topAnchor constant:4],
        [close.leadingAnchor constraintEqualToAnchor:safe.leadingAnchor constant:4],
        [close.widthAnchor constraintEqualToConstant:48], [close.heightAnchor constraintEqualToConstant:48],
        [_torch.topAnchor constraintEqualToAnchor:close.topAnchor],
        [_torch.trailingAnchor constraintEqualToAnchor:safe.trailingAnchor constant:-4],
        [_torch.widthAnchor constraintEqualToConstant:48], [_torch.heightAnchor constraintEqualToConstant:48],
        [hint.centerXAnchor constraintEqualToAnchor:self.view.centerXAnchor],
        [hint.bottomAnchor constraintEqualToAnchor:safe.bottomAnchor constant:-48],
    ]];
}

- (void)viewDidLayoutSubviews {
    [super viewDidLayoutSubviews];
    _preview.frame = self.view.bounds;
    // iPad、折叠屏展开后可以横屏，画面方向跟着界面走
    AVCaptureConnection *connection = _preview.connection;
    if (connection.isVideoOrientationSupported) {
        switch (self.view.window.windowScene.interfaceOrientation) {
            case UIInterfaceOrientationLandscapeLeft: connection.videoOrientation = AVCaptureVideoOrientationLandscapeLeft; break;
            case UIInterfaceOrientationLandscapeRight: connection.videoOrientation = AVCaptureVideoOrientationLandscapeRight; break;
            case UIInterfaceOrientationPortraitUpsideDown: connection.videoOrientation = AVCaptureVideoOrientationPortraitUpsideDown; break;
            default: connection.videoOrientation = AVCaptureVideoOrientationPortrait; break;
        }
    }
}

- (void)viewDidAppear:(BOOL)animated {
    [super viewDidAppear:animated];
    if (!_preview) { [self finish:KRFail(@"unavailable", @"相机不可用")]; return; }
    // startRunning 会阻塞，不能放主线程
    dispatch_async(_queue, ^{ [self->_session startRunning]; });
}

- (void)viewWillDisappear:(BOOL)animated {
    [super viewWillDisappear:animated];
    dispatch_async(_queue, ^{ [self->_session stopRunning]; });
}

- (void)captureOutput:(AVCaptureOutput *)output didOutputMetadataObjects:(NSArray<__kindof AVMetadataObject *> *)objects fromConnection:(AVCaptureConnection *)connection {
    for (AVMetadataObject *o in objects) {
        if (![o isKindOfClass:[AVMetadataMachineReadableCodeObject class]]) continue;
        NSString *text = ((AVMetadataMachineReadableCodeObject *)o).stringValue;
        if (text.length) { [self finish:KROk(@{@"text": text})]; return; }
    }
}

- (void)toggleTorch {
    if (![_device lockForConfiguration:nil]) return;
    BOOL on = _device.torchMode != AVCaptureTorchModeOn;
    _device.torchMode = on ? AVCaptureTorchModeOn : AVCaptureTorchModeOff;
    [_device unlockForConfiguration];
    [_torch setImage:[UIImage systemImageNamed:on ? @"flashlight.on.fill" : @"flashlight.off.fill"] forState:UIControlStateNormal];
}

- (void)cancel { [self finish:KRFail(@"cancelled", @"已取消")]; }

/// 先关页面再回调：共享层拿到结果会立刻跳转，此时扫码页必须已经不在栈上
- (void)finish:(NSDictionary *)result {
    void (^callback)(NSDictionary *) = self.onResult;
    if (!callback) return;
    self.onResult = nil;
    [self dismissViewControllerAnimated:YES completion:^{ callback(result); }];
}

@end

@implementation KRScanModule

- (id)scan:(NSDictionary *)args {
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(dispatch_get_main_queue(), ^{
        KRScanViewController *vc = [KRScanViewController new];
        vc.modalPresentationStyle = UIModalPresentationFullScreen;
        vc.onResult = ^(NSDictionary *result) { KRReply(cb, result); };
        [[KRSystemModule topController] presentViewController:vc animated:YES completion:nil];
    });
    return nil;
}

@end
