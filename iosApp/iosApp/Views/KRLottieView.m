#import "KRLottieView.h"
#import "iosApp-Swift.h"

@interface KRLottieView ()
@property (nonatomic, strong) KuiklyRenderCallback css_onFinish;
@property (nonatomic, strong) KuiklyRenderCallback css_onError;
@end

@implementation KRLottieView {
    KRLottiePlayer *_player;
    BOOL _applyQueued;
}
@synthesize hr_rootView;

- (instancetype)initWithFrame:(CGRect)frame {
    if (self = [super initWithFrame:frame]) {
        _player = [[KRLottiePlayer alloc] initWithFrame:self.bounds];
        // 只负责显示，点击交给外层
        self.userInteractionEnabled = NO;
        __weak typeof(self) weakSelf = self;
        _player.onFinish = ^{
            __strong typeof(weakSelf) self = weakSelf;
            if (self.css_onFinish) self.css_onFinish(@{});
        };
        _player.onError = ^(NSString *message) {
            __strong typeof(weakSelf) self = weakSelf;
            if (self.css_onError) self.css_onError(@{ @"message": message });
        };
        [self addSubview:_player];
    }
    return self;
}

- (void)setFrame:(CGRect)frame {
    [super setFrame:frame];
    _player.frame = self.bounds;
}

#pragma mark - KuiklyRenderViewExportProtocol

- (void)hrv_setPropWithKey:(NSString *)propKey propValue:(id)propValue {
    KUIKLY_SET_CSS_COMMON_PROP;
}

- (void)hrv_callWithMethod:(NSString *)method params:(NSString *)params callback:(KuiklyRenderCallback)callback {
    KUIKLY_CALL_CSS_METHOD;
}

#pragma mark - 属性

- (void)setCss_loop:(NSNumber *)value { _player.loop = value.boolValue; }
- (void)setCss_speed:(NSNumber *)value { _player.speed = value.doubleValue; }

- (void)setCss_progress:(NSNumber *)value {
    _player.progress = value.doubleValue;
    [self applyLater];
}

- (void)setCss_playing:(NSNumber *)value {
    _player.playing = value.boolValue;
    [self applyLater];
}

- (void)setCss_source:(NSString *)value {
    if (value.length) [_player load:value];
}

/// 等同一批属性都设置完再执行
- (void)applyLater {
    if (_applyQueued) return;
    _applyQueued = YES;
    __weak typeof(self) weakSelf = self;
    dispatch_async(dispatch_get_main_queue(), ^{
        __strong typeof(weakSelf) self = weakSelf;
        if (!self) return;
        self->_applyQueued = NO;
        [self->_player apply];
    });
}

@end
