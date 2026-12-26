#import "KRAudioModule.h"
#import "KRModuleSupport.h"
#import <AVFoundation/AVFoundation.h>

// 录音和播放都是进程级一份：开始和停止可能来自不同页面的 Module 实例
static AVAudioRecorder *gRecorder;
static BOOL gInterrupted;
static AVPlayer *gPlayer;
static BOOL gEnded;

@implementation KRAudioModule

+ (void)initialize {
    if (self != KRAudioModule.class) return;
    NSNotificationCenter *center = NSNotificationCenter.defaultCenter;
    [center addObserverForName:AVAudioSessionInterruptionNotification object:nil queue:NSOperationQueue.mainQueue usingBlock:^(NSNotification *n) {
        if ([n.userInfo[AVAudioSessionInterruptionTypeKey] integerValue] != AVAudioSessionInterruptionTypeBegan) return;
        if (gRecorder) gInterrupted = YES;
        [gPlayer pause];
    }];
    [center addObserverForName:AVPlayerItemDidPlayToEndTimeNotification object:nil queue:NSOperationQueue.mainQueue usingBlock:^(NSNotification *n) {
        if (n.object == gPlayer.currentItem) gEnded = YES;
    }];
}

static void Deactivate(void) {
    if (gRecorder || gPlayer) return;
    // 让被打断的其他 App 继续播放
    [AVAudioSession.sharedInstance setActive:NO withOptions:AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation error:nil];
}

static double Milliseconds(CMTime time) { return CMTIME_IS_NUMERIC(time) ? CMTimeGetSeconds(time) * 1000 : 0; }

#pragma mark - 录音

- (id)recordStart:(NSDictionary *)args {
    NSURL *file = [NSURL fileURLWithPath:KRStr(KRArgs(args)[@"path"])];
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(dispatch_get_main_queue(), ^{
        [NSFileManager.defaultManager createDirectoryAtURL:file.URLByDeletingLastPathComponent withIntermediateDirectories:YES attributes:nil error:nil];
        AVAudioSession *session = AVAudioSession.sharedInstance;
        [session setCategory:AVAudioSessionCategoryPlayAndRecord withOptions:AVAudioSessionCategoryOptionDefaultToSpeaker | AVAudioSessionCategoryOptionAllowBluetooth error:nil];
        NSError *error;
        [session setActive:YES error:&error];
        AVAudioRecorder *recorder = error ? nil : [[AVAudioRecorder alloc] initWithURL:file settings:@{
            AVFormatIDKey: @(kAudioFormatMPEG4AAC), AVSampleRateKey: @44100, AVNumberOfChannelsKey: @1, AVEncoderBitRateKey: @64000,
        } error:&error];
        recorder.meteringEnabled = YES;
        if (![recorder record]) {
            Deactivate();
            KRReply(cb, KRFail(@"failed", error.localizedDescription ?: @"无法录音"));
            return;
        }
        gRecorder = recorder;
        gInterrupted = NO;
        KRReply(cb, KROk(nil));
    });
    return nil;
}

- (id)recordStatus:(NSDictionary *)args {
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(dispatch_get_main_queue(), ^{
        if (!gRecorder || gInterrupted) { KRReply(cb, KRFail(@"interrupted", @"录音中断了")); return; }
        [gRecorder updateMeters];
        KRReply(cb, KROk(@{@"ms": @((long long)(gRecorder.currentTime * 1000)), @"db": @([gRecorder peakPowerForChannel:0])}));
    });
    return nil;
}

- (id)recordStop:(NSDictionary *)args {
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(dispatch_get_main_queue(), ^{
        AVAudioRecorder *recorder = gRecorder;
        if (!recorder) { KRReply(cb, KRFail(@"idle", @"没有在录音")); return; }
        // 停止后 currentTime 归零，先取出来
        long long ms = (long long)(recorder.currentTime * 1000);
        [recorder stop];
        gRecorder = nil;
        Deactivate();
        NSDictionary *info = [NSFileManager.defaultManager attributesOfItemAtPath:recorder.url.path error:nil];
        KRReply(cb, info.fileSize > 0 ? KROk(@{@"ms": @(ms), @"size": @(info.fileSize)}) : KRFail(@"too_short", @"录音时间太短"));
    });
    return nil;
}

- (id)recordCancel:(NSDictionary *)args {
    dispatch_async(dispatch_get_main_queue(), ^{
        AVAudioRecorder *recorder = gRecorder;
        if (!recorder) return;
        [recorder stop];
        [recorder deleteRecording];
        gRecorder = nil;
        Deactivate();
    });
    return nil;
}

#pragma mark - 播放

- (id)playStart:(NSDictionary *)args {
    NSString *source = KRStr(KRArgs(args)[@"source"]);
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(dispatch_get_main_queue(), ^{
        [gPlayer pause];
        NSURL *url = [source hasPrefix:@"http"] ? [NSURL URLWithString:source] : [NSURL fileURLWithPath:source];
        AVPlayerItem *item = url ? [AVPlayerItem playerItemWithURL:url] : nil;
        if (!item) { gPlayer = nil; Deactivate(); KRReply(cb, KRFail(@"failed", @"无法播放")); return; }
        [AVAudioSession.sharedInstance setCategory:AVAudioSessionCategoryPlayback error:nil];
        [AVAudioSession.sharedInstance setActive:YES error:nil];
        AVPlayer *player = [AVPlayer playerWithPlayerItem:item];
        gPlayer = player;
        gEnded = NO;
        [player play];
        [self waitReady:item player:player callback:cb];
    });
    return nil;
}

/// 等到能播放再回调；共享层等 20 秒没有结果会停掉
- (void)waitReady:(AVPlayerItem *)item player:(AVPlayer *)player callback:(KuiklyRenderCallback)cb {
    if (gPlayer != player) { KRReply(cb, KROk(nil)); return; }
    if (item.status == AVPlayerItemStatusReadyToPlay) { KRReply(cb, KROk(nil)); return; }
    if (item.status == AVPlayerItemStatusFailed) {
        gPlayer = nil;
        Deactivate();
        KRReply(cb, KRFail(@"failed", item.error.localizedDescription ?: @"无法播放"));
        return;
    }
    dispatch_after(dispatch_time(DISPATCH_TIME_NOW, 50 * NSEC_PER_MSEC), dispatch_get_main_queue(), ^{ [self waitReady:item player:player callback:cb]; });
}

- (id)playStatus:(NSDictionary *)args {
    KuiklyRenderCallback cb = KRCallback(args);
    dispatch_async(dispatch_get_main_queue(), ^{
        AVPlayer *player = gPlayer;
        if (!player || player.currentItem.status == AVPlayerItemStatusFailed) { KRReply(cb, KRFail(@"idle", @"没有在播放")); return; }
        NSString *state = gEnded ? @"ended" : (player.rate == 0 ? @"paused" : @"playing");
        KRReply(cb, KROk(@{@"state": state, @"ms": @((long long)Milliseconds(player.currentTime)), @"durationMs": @((long long)Milliseconds(player.currentItem.duration))}));
    });
    return nil;
}

- (id)playPause:(NSDictionary *)args {
    dispatch_async(dispatch_get_main_queue(), ^{ [gPlayer pause]; });
    return nil;
}

- (id)playResume:(NSDictionary *)args {
    dispatch_async(dispatch_get_main_queue(), ^{ [gPlayer play]; });
    return nil;
}

- (id)playSeek:(NSDictionary *)args {
    double ms = [KRArgs(args)[@"ms"] doubleValue];
    dispatch_async(dispatch_get_main_queue(), ^{ [gPlayer seekToTime:CMTimeMakeWithSeconds(ms / 1000, 1000)]; });
    return nil;
}

- (id)playStop:(NSDictionary *)args {
    dispatch_async(dispatch_get_main_queue(), ^{
        [gPlayer pause];
        gPlayer = nil;
        Deactivate();
    });
    return nil;
}

@end
