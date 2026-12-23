#import <AVFoundation/AVFoundation.h>
#import <UIKit/UIKit.h>
#import <OpenKuiklyIOSRender/KRVideoView.h>

/// 共享层 AppVideo 的 iOS 落地：AVPlayer + AVPlayerLayer。
/// 必须注册：没有实现时 Kuikly 的 KRVideoView 会触发断言。协议见 docs/modules/native-view.md
@interface KRSystemVideoView : UIView <KRVideoViewProtocol>
- (instancetype)initWithFrame:(CGRect)frame src:(NSString *)src;
@end

@implementation KRSystemVideoView {
    NSString *_src;
    AVPlayer *_player;
    id _timeObserver;
    BOOL _wantPlay;
    BOOL _muted;
    BOOL _ended;
    BOOL _firstFrame;
    CGFloat _rate;
}
@synthesize krv_delegate;

+ (void)load {
    [KRVideoView registerVideoViewCreator:^id<KRVideoViewProtocol>(NSString *src, CGRect frame) {
        return [[KRSystemVideoView alloc] initWithFrame:frame src:src];
    }];
}

+ (Class)layerClass { return [AVPlayerLayer class]; }

- (AVPlayerLayer *)playerLayer { return (AVPlayerLayer *)self.layer; }

- (instancetype)initWithFrame:(CGRect)frame src:(NSString *)src {
    if (self = [super initWithFrame:frame]) {
        _src = [src copy];
        _rate = 1;
        // 点击、拖动都由上层的 Kuikly 控制条处理
        self.userInteractionEnabled = NO;
    }
    return self;
}

- (void)dealloc { [self releasePlayer]; }

- (void)ensurePlayer {
    if (_player) return;
    NSURL *url = [NSURL URLWithString:_src];
    if (!url && [_src hasPrefix:@"file://"]) url = [NSURL fileURLWithPath:[_src substringFromIndex:7]];
    if (!url) {
        __weak typeof(self) weakSelf = self;
        dispatch_async(dispatch_get_main_queue(), ^{ [weakSelf notify:KRVideoPlayStateFaild info:@{@"message" : @"invalid url"}]; });
        return;
    }
    AVPlayerItem *item = [AVPlayerItem playerItemWithURL:url];
    _player = [AVPlayer playerWithPlayerItem:item];
    _player.muted = _muted;
    self.playerLayer.player = _player;
    [item addObserver:self forKeyPath:@"status" options:NSKeyValueObservingOptionNew context:nil];
    [_player addObserver:self forKeyPath:@"timeControlStatus" options:NSKeyValueObservingOptionNew context:nil];
    [self.playerLayer addObserver:self forKeyPath:@"readyForDisplay" options:NSKeyValueObservingOptionNew context:nil];
    NSNotificationCenter *center = [NSNotificationCenter defaultCenter];
    [center addObserver:self selector:@selector(didPlayToEnd) name:AVPlayerItemDidPlayToEndTimeNotification object:item];
    [center addObserver:self selector:@selector(didFail) name:AVPlayerItemFailedToPlayToEndTimeNotification object:item];
    __weak typeof(self) weakSelf = self;
    _timeObserver = [_player addPeriodicTimeObserverForInterval:CMTimeMakeWithSeconds(0.25, 600) queue:dispatch_get_main_queue() usingBlock:^(CMTime time) {
        [weakSelf notifyTime:time];
    }];
}

- (void)releasePlayer {
    if (!_player) return;
    [_player pause];
    [[NSNotificationCenter defaultCenter] removeObserver:self];
    [_player.currentItem removeObserver:self forKeyPath:@"status"];
    [_player removeObserver:self forKeyPath:@"timeControlStatus"];
    [self.playerLayer removeObserver:self forKeyPath:@"readyForDisplay"];
    if (_timeObserver) [_player removeTimeObserver:_timeObserver];
    _timeObserver = nil;
    self.playerLayer.player = nil;
    _player = nil;
}

- (void)observeValueForKeyPath:(NSString *)keyPath ofObject:(id)object change:(NSDictionary *)change context:(void *)context {
    // KVO 可能在后台线程触发
    __weak typeof(self) weakSelf = self;
    dispatch_async(dispatch_get_main_queue(), ^{ [weakSelf handleChange:keyPath]; });
}

- (void)handleChange:(NSString *)keyPath {
    if (!_player) return;
    if ([keyPath isEqualToString:@"status"]) {
        if (_player.currentItem.status == AVPlayerItemStatusFailed) [self didFail];
        if (_player.currentItem.status == AVPlayerItemStatusReadyToPlay) {
            [self notifyTime:_player.currentTime];
            if (!_wantPlay) [self notify:KRVideoPlayStatePaused info:@{}];
        }
    } else if ([keyPath isEqualToString:@"readyForDisplay"]) {
        if (self.playerLayer.readyForDisplay && !_firstFrame) {
            _firstFrame = YES;
            [self.krv_delegate videoFirstFrameDidDisplay];
        }
    } else if (!_ended) {
        switch (_player.timeControlStatus) {
            case AVPlayerTimeControlStatusPlaying: [self notify:KRVideoPlayStatePlaying info:@{}]; break;
            case AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate: [self notify:KRVideoPlayStateCaching info:@{}]; break;
            case AVPlayerTimeControlStatusPaused: [self notify:KRVideoPlayStatePaused info:@{}]; break;
        }
    }
}

- (void)didPlayToEnd {
    _ended = YES;
    [self notifyTime:_player.currentTime];
    [self notify:KRVideoPlayStatePlayEnd info:@{}];
}

- (void)didFail {
    NSString *message = _player.currentItem.error.localizedDescription ?: @"";
    [self releasePlayer];
    [self notify:KRVideoPlayStateFaild info:@{@"message" : message}];
}

- (void)notify:(KRVideoPlayState)state info:(NSDictionary *)info {
    [self.krv_delegate videoPlayStateDidChangedWithState:state extInfo:info];
}

- (void)notifyTime:(CMTime)time {
    CMTime duration = _player.currentItem.duration;
    if (!CMTIME_IS_NUMERIC(time)) return;
    // 直播流没有总时长
    double total = CMTIME_IS_NUMERIC(duration) ? CMTimeGetSeconds(duration) : 0;
    [self.krv_delegate playTimeDidChangedWithCurrentTime:(NSUInteger)(MAX(0, CMTimeGetSeconds(time)) * 1000) totalTime:(NSUInteger)(MAX(0, total) * 1000)];
}

#pragma mark - KRVideoViewProtocol

- (void)krv_preplay { [self ensurePlayer]; }

- (void)krv_play {
    _wantPlay = YES;
    _ended = NO;
    [self ensurePlayer];
    // 静音开关打开时也要有声音，与主流视频 App 一致；静音播放不抢占其他 App 的音乐
    if (!_muted) [[AVAudioSession sharedInstance] setCategory:AVAudioSessionCategoryPlayback error:nil];
    // rate 设为非 0 即开始播放
    _player.rate = _rate;
}

- (void)krv_pause {
    _wantPlay = NO;
    [self ensurePlayer];
    [_player pause];
}

- (void)krv_stop { [self releasePlayer]; }

- (void)krv_setVideoContentMode:(KRVideoViewContentMode)mode {
    switch (mode) {
        case KRVideoViewContentModeScaleAspectFit: self.playerLayer.videoGravity = AVLayerVideoGravityResizeAspect; break;
        case KRVideoViewContentModeScaleAspectFill: self.playerLayer.videoGravity = AVLayerVideoGravityResizeAspectFill; break;
        case KRVideoViewContentModeScaleToFill: self.playerLayer.videoGravity = AVLayerVideoGravityResize; break;
    }
}

- (void)krv_setMuted:(BOOL)muted {
    _muted = muted;
    _player.muted = muted;
    if (!muted && _wantPlay) [[AVAudioSession sharedInstance] setCategory:AVAudioSessionCategoryPlayback error:nil];
}

- (void)krv_setRate:(CGFloat)rate {
    _rate = rate > 0 ? rate : 1;
    if (_player.rate > 0) _player.rate = _rate;
}

- (void)krv_seekToTime:(NSUInteger)seekTotime {
    _ended = NO;
    CMTime time = CMTimeMakeWithSeconds(seekTotime / 1000.0, 600);
    // 允许 0.3 秒误差，跳转明显更快
    CMTime tolerance = CMTimeMakeWithSeconds(0.3, 600);
    [_player seekToTime:time toleranceBefore:tolerance toleranceAfter:tolerance];
}

/// `seekTo` = 毫秒#序号#跳转后是否播放
- (void)krv_setPropWithKey:(NSString *)propKey propValue:(id)propValue {
    if (![propKey isEqualToString:@"seekTo"] || ![propValue isKindOfClass:[NSString class]]) return;
    NSArray<NSString *> *parts = [(NSString *)propValue componentsSeparatedByString:@"#"];
    [self krv_seekToTime:(NSUInteger)MAX(0, parts.firstObject.integerValue)];
    if (parts.count > 2 && [parts[2] isEqualToString:@"1"]) [self krv_play];
}

@end
