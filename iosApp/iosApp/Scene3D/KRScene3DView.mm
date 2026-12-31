#import "KRScene3DView.h"
#import <QuartzCore/CAMetalLayer.h>
#import "KRSceneCanvas.h"
#include "OrbitCamera.h"
#include "Scene3DCore.h"

using namespace filament::math;

/// CADisplayLink 会强引用目标，用弱代理避免视图泄漏
@interface KRSceneTicker : NSObject
@property (nonatomic, weak) id target;
@property (nonatomic) SEL action;
- (void)tick:(CADisplayLink *)link;
@end

@implementation KRSceneTicker
- (void)tick:(CADisplayLink *)link {
#pragma clang diagnostic push
#pragma clang diagnostic ignored "-Warc-performSelector-leaks"
    [self.target performSelector:self.action withObject:link];
#pragma clang diagnostic pop
}
@end

@interface KRScene3DView ()
@property (nonatomic, strong) KuiklyRenderCallback css_onReady;
@property (nonatomic, strong) KuiklyRenderCallback css_onError;
@property (nonatomic, strong) KuiklyRenderCallback css_onTap;
@property (nonatomic, strong) KuiklyRenderCallback css_onAnchors;
@end

static float3 KRVector(NSArray<NSNumber *> *v) { return {v[0].floatValue, v[1].floatValue, v[2].floatValue}; }

static id KRSceneJSON(id text) {
    NSData *data = [[text description] dataUsingEncoding:NSUTF8StringEncoding];
    return data ? [NSJSONSerialization JSONObjectWithData:data options:0 error:nil] : nil;
}

static Scene3DCore::Bytes KRBytes(NSData *data) {
    auto *bytes = static_cast<const uint8_t *>(data.bytes);
    return Scene3DCore::Bytes(bytes, bytes + data.length);
}

/// 绝对路径从本地读，其余从安装包读
static NSData *KRSceneFile(NSString *path) {
    return [NSData dataWithContentsOfFile:[path hasPrefix:@"/"] ? path : [NSBundle.mainBundle.resourcePath stringByAppendingPathComponent:path]];
}

@implementation KRScene3DView {
    std::unique_ptr<Scene3DCore> _core;
    OrbitCamera _orbit;
    KRSceneCanvas *_canvas;
    dispatch_queue_t _worker;
    CADisplayLink *_link;
    NSString *_model, *_environment, *_background;
    NSArray<NSDictionary *> *_rotations, *_anchors;
    NSDictionary *_texture;
    NSInteger _textureVersion;
    BOOL _started, _ready, _animate, _cameraSet, _moving, _touching;
    CFTimeInterval _last;
}
@synthesize hr_rootView;

+ (Class)layerClass { return CAMetalLayer.class; }

- (instancetype)initWithFrame:(CGRect)frame {
    if (self = [super initWithFrame:frame]) {
        _animate = YES;
        _background = @"transparent";
        _canvas = [KRSceneCanvas new];
        _worker = dispatch_queue_create("com.carai.scene3d", DISPATCH_QUEUE_SERIAL);
        self.opaque = NO;
        self.layer.opaque = NO;
        self.layer.contentsScale = UIScreen.mainScreen.nativeScale;
        KRSceneTicker *ticker = [KRSceneTicker new];
        ticker.target = self;
        ticker.action = @selector(onFrame:);
        _link = [CADisplayLink displayLinkWithTarget:ticker selector:@selector(tick:)];
        _link.paused = YES;
        [_link addToRunLoop:NSRunLoop.mainRunLoop forMode:NSRunLoopCommonModes];
        UIPanGestureRecognizer *pan = [[UIPanGestureRecognizer alloc] initWithTarget:self action:@selector(onPan:)];
        pan.maximumNumberOfTouches = 1;
        pan.delegate = self;
        UIPinchGestureRecognizer *pinch = [[UIPinchGestureRecognizer alloc] initWithTarget:self action:@selector(onPinch:)];
        UITapGestureRecognizer *tap = [[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(onTapped:)];
        for (UIGestureRecognizer *g in @[ pan, pinch, tap ]) [self addGestureRecognizer:g];
        // 切到后台后不能再提交画面，否则系统会结束 App
        [NSNotificationCenter.defaultCenter addObserver:self selector:@selector(requestFrame) name:UIApplicationDidBecomeActiveNotification object:nil];
        [NSNotificationCenter.defaultCenter addObserver:self selector:@selector(pause) name:UIApplicationWillResignActiveNotification object:nil];
    }
    return self;
}

- (void)dealloc {
    [NSNotificationCenter.defaultCenter removeObserver:self];
    [_link invalidate];
}

- (void)layoutSubviews {
    [super layoutSubviews];
    CGFloat scale = self.layer.contentsScale;
    CGSize size = CGSizeMake(self.bounds.size.width * scale, self.bounds.size.height * scale);
    ((CAMetalLayer *)self.layer).drawableSize = size;
    if (_core && size.width >= 1 && size.height >= 1) _core->resize(uint32_t(size.width), uint32_t(size.height));
    [self startIfPossible];
    [self requestFrame];
}

- (void)didMoveToWindow {
    [super didMoveToWindow];
    if (self.window) [self requestFrame]; else [self pause];
}

#pragma mark - KuiklyRenderViewExportProtocol

- (void)hrv_setPropWithKey:(NSString *)propKey propValue:(id)propValue { KUIKLY_SET_CSS_COMMON_PROP; }

/// Kuikly 的 KUIKLY_CALL_CSS_METHOD 在 C++ 混编文件里编译不过，直接分发
- (void)hrv_callWithMethod:(NSString *)method params:(NSString *)params callback:(KuiklyRenderCallback)callback {
    NSArray<NSString *> *at = [params componentsSeparatedByString:@","];
    if (![method isEqualToString:@"pick"] || at.count != 2) return;
    [self pick:CGPointMake(at[0].doubleValue, at[1].doubleValue) done:^(NSString *node) { if (callback) callback(@{@"node" : node}); }];
}

#pragma mark - 属性

- (void)setCss_model:(NSString *)value {
    if (!value.length) return;
    _model = value;
    // 等同一批属性都设置完再启动，保证回调已经就绪
    __weak typeof(self) weakSelf = self;
    dispatch_async(dispatch_get_main_queue(), ^{ [weakSelf startIfPossible]; });
}

- (void)setCss_animate:(NSNumber *)value { _animate = value.boolValue; }

- (void)setCss_scene:(NSString *)value {
    NSDictionary *json = KRSceneJSON(value);
    if (![json isKindOfClass:NSDictionary.class]) return;
    BOOL changed = ![_environment isEqual:json[@"environment"]];
    _environment = json[@"environment"];
    _background = json[@"background"] ?: @"skybox";
    [self applyBackground];
    if (changed) [self applyEnvironment];
}

- (void)setCss_camera:(NSString *)value {
    NSDictionary *json = KRSceneJSON(value);
    if (![json isKindOfClass:NSDictionary.class]) return;
    _orbit.minDistance = [json[@"minDistance"] floatValue];
    _orbit.maxDistance = [json[@"maxDistance"] floatValue];
    _orbit.set({[json[@"yaw"] floatValue], [json[@"pitch"] floatValue], [json[@"distance"] floatValue], KRVector(json[@"target"])}, _animate && _cameraSet && ![json[@"jump"] boolValue]);
    _cameraSet = YES;
    [self requestFrame];
}

- (void)setCss_move:(NSString *)value {
    NSDictionary *json = KRSceneJSON(value);
    if (![json isKindOfClass:NSDictionary.class]) return;
    NSArray *start = json[@"from"];
    float3 from{0, 0, 0};
    const BOOL hasFrom = [start isKindOfClass:NSArray.class];
    if (hasFrom) from = KRVector(start);
    _orbit.move(hasFrom ? &from : nullptr, KRVector(json[@"to"]), _animate ? [json[@"seconds"] floatValue] : 0, [json[@"speedUp"] boolValue]);
    [self requestFrame];
}

- (void)setCss_rotations:(NSString *)value {
    _rotations = KRSceneJSON(value);
    if (_ready) [self applyRotations:_animate];
}

- (void)setCss_texture:(NSString *)value {
    _texture = KRSceneJSON(value);
    if (_ready) [self applyTexture:nil];
}

- (void)setCss_anchors:(NSString *)value {
    _anchors = KRSceneJSON(value);
    [self emitAnchors];
}

#pragma mark - 加载

/// 要等有了尺寸才能创建画布
- (void)startIfPossible {
    CGSize size = ((CAMetalLayer *)self.layer).drawableSize;
    if (_started || !_model || size.width < 1 || size.height < 1) return;
    _started = YES;
    _core = std::make_unique<Scene3DCore>(filament::backend::Backend::METAL, (__bridge void *)self.layer, uint32_t(size.width), uint32_t(size.height));
    [self applyBackground];
    [self applyEnvironment];
    NSString *model = _model;
    __weak typeof(self) weakSelf = self;
    dispatch_async(_worker, ^{
        NSData *glb = KRSceneFile([model stringByAppendingPathComponent:@"model.glb"]);
        NSData *json = KRSceneFile([model stringByAppendingPathComponent:@"model.json"]);
        dispatch_async(dispatch_get_main_queue(), ^{ [weakSelf onModel:glb manifest:json]; });
    });
}

- (void)onModel:(NSData *)glb manifest:(NSData *)json {
    NSString *manifest = json ? [[NSString alloc] initWithData:json encoding:NSUTF8StringEncoding] : nil;
    if (!glb || !manifest || !_core->loadModel(KRBytes(glb))) {
        if (self.css_onError) self.css_onError(@{@"message" : [@"模型打不开：" stringByAppendingString:_model]});
        return;
    }
    // 先摆好姿势和涂装，再告诉界面，避免先闪一下白车
    _ready = YES;
    [self applyRotations:NO];
    __weak typeof(self) weakSelf = self;
    [self applyTexture:^{
        __strong typeof(weakSelf) self = weakSelf;
        if (self.css_onReady) self.css_onReady(@{@"manifest" : manifest});
        [self emitAnchors];
    }];
}

- (void)applyBackground {
    if (!_core) return;
    float4 color{0, 0, 0, 1};
    // 有背景时告诉系统不用和下面的内容混合，滚动时省一次合成
    self.layer.opaque = ![_background isEqualToString:@"transparent"];
    auto kind = [_background isEqualToString:@"transparent"] ? Scene3DCore::Background::Transparent : Scene3DCore::Background::Skybox;
    if ([_background hasPrefix:@"#"]) {
        kind = Scene3DCore::Background::Color;
        CGFloat r, g, b, a;
        [[KRSceneCanvas color:_background] getRed:&r green:&g blue:&b alpha:&a];
        color = {float(pow(r, 2.2)), float(pow(g, 2.2)), float(pow(b, 2.2)), 1};
    }
    _core->setBackground(kind, color);
    [self requestFrame];
}

- (void)applyEnvironment {
    NSString *dir = _environment;
    if (!_core || !dir.length) return;
    __weak typeof(self) weakSelf = self;
    dispatch_async(_worker, ^{
        NSData *ibl = KRSceneFile([dir stringByAppendingPathComponent:@"ibl.ktx"]), *sky = KRSceneFile([dir stringByAppendingPathComponent:@"skybox.ktx"]);
        NSData *json = KRSceneFile([dir stringByAppendingPathComponent:@"env.json"]);
        NSDictionary *info = json ? [NSJSONSerialization JSONObjectWithData:json options:0 error:nil] : nil;
        dispatch_async(dispatch_get_main_queue(), ^{
            __strong typeof(weakSelf) self = weakSelf;
            // 连续切换时只用最后一个
            if (!self || ![dir isEqualToString:self->_environment]) return;
            if (!ibl || !sky || !info) {
                if (self.css_onError) self.css_onError(@{@"message" : [@"场景打不开：" stringByAppendingString:dir]});
                return;
            }
            NSDictionary *sun = info[@"sun"];
            Scene3DCore::Environment env;
            env.ibl = KRBytes(ibl);
            env.skybox = KRBytes(sky);
            env.intensity = [info[@"intensity"] floatValue];
            env.sunDirection = KRVector(sun[@"direction"]);
            env.sunColor = KRVector(sun[@"color"]);
            env.sunIntensity = [sun[@"intensity"] floatValue];
            self->_core->setEnvironment(env);
            [self requestFrame];
        });
    });
}

- (void)applyRotations:(BOOL)animate {
    for (NSDictionary *r in _rotations) _core->rotateNode([r[@"node"] UTF8String], KRVector(r[@"axis"]), [r[@"degrees"] floatValue], animate);
    [self requestFrame];
}

- (void)applyTexture:(void (^)(void))done {
    NSDictionary *spec = _texture;
    if (!spec) { if (done) done(); return; }
    NSInteger version = ++_textureVersion;
    __weak typeof(self) weakSelf = self;
    dispatch_async(_worker, ^{
        __strong typeof(weakSelf) self = weakSelf;
        // 拖动时会连着来很多次，排到时已经不是最新的就跳过
        uint32_t size = 0;
        NSData *pixels = self && version == self->_textureVersion ? [self->_canvas draw:spec size:&size] : nil;
        dispatch_async(dispatch_get_main_queue(), ^{
            __strong typeof(weakSelf) self = weakSelf;
            if (self && pixels) {
                self->_core->setTexture([spec[@"material"] UTF8String], size, size, KRBytes(pixels));
                [self requestFrame];
            }
            if (done) done();
        });
    });
}

#pragma mark - 出帧：只在有变化时画

- (void)requestFrame {
    if (!_core || !self.window || UIApplication.sharedApplication.applicationState == UIApplicationStateBackground) return;
    _link.paused = NO;
}

- (void)pause { _link.paused = YES; }

- (void)onFrame:(CADisplayLink *)link {
    // 停了一会儿再动时按一帧算，不会一下跳到终点
    const float dt = float(MIN(MAX(link.timestamp - _last, 0), 0.05));
    _last = link.timestamp;
    const bool gliding = _orbit.step(dt);
    _core->setCamera(_orbit.at);
    const bool busy = _core->render(link.timestamp);
    [self setMoving:gliding || busy || _touching];
    if (!gliding && !busy) _link.paused = YES;
}

- (void)setMoving:(BOOL)value {
    if (value && !_moving) {
        _moving = YES;
        if (self.css_onAnchors) self.css_onAnchors(@{@"moving" : @YES});
    } else if (!value) {
        _moving = NO;
        [self emitAnchors];
    }
}

- (void)emitAnchors {
    if (!_ready || _moving || !_anchors.count || !self.css_onAnchors) return;
    _core->setCamera(_orbit.at);
    CGFloat scale = self.layer.contentsScale;
    NSMutableArray *items = [NSMutableArray array];
    for (NSDictionary *anchor in _anchors) {
        float3 point = KRVector(anchor[@"position"]);
        float2 at{0, 0};
        bool visible = _core->project(point, &at) && _orbit.faces(point);
        [items addObject:@{@"id" : anchor[@"id"], @"x" : @(at.x / scale), @"y" : @(at.y / scale), @"visible" : @(visible)}];
    }
    self.css_onAnchors(@{@"moving" : @NO, @"items" : items});
}

- (void)pick:(CGPoint)at done:(void (^)(NSString *))done {
    if (!_ready) return done(@"");
    CGFloat scale = self.layer.contentsScale;
    _core->pick(float(at.x * scale), float(at.y * scale), [done](std::string node) { done(@(node.c_str())); });
    [self requestFrame];
}

#pragma mark - 手势

/// 手指从车上开始滑就是转车：外层的列表要等这个手势不成立才能滚
- (BOOL)gestureRecognizer:(UIGestureRecognizer *)g shouldBeRequiredToFailByGestureRecognizer:(UIGestureRecognizer *)other {
    return [other.view isKindOfClass:UIScrollView.class] && [self isDescendantOfView:other.view];
}

- (void)onPan:(UIPanGestureRecognizer *)g {
    if (g.state == UIGestureRecognizerStateBegan) _orbit.stop();
    _touching = g.state == UIGestureRecognizerStateBegan || g.state == UIGestureRecognizerStateChanged;
    CGPoint move = [g translationInView:self];
    [g setTranslation:CGPointZero inView:self];
    _orbit.drag(float(move.x), float(move.y));
    if (g.state == UIGestureRecognizerStateEnded && _animate) {
        CGPoint v = [g velocityInView:self];
        _orbit.fling(float(v.x), float(v.y));
    }
    [self requestFrame];
}

- (void)onPinch:(UIPinchGestureRecognizer *)g {
    _touching = g.state == UIGestureRecognizerStateBegan || g.state == UIGestureRecognizerStateChanged;
    _orbit.zoom(float(g.scale));
    g.scale = 1;
    [self requestFrame];
}

- (void)onTapped:(UITapGestureRecognizer *)g {
    __weak typeof(self) weakSelf = self;
    [self pick:[g locationInView:self] done:^(NSString *node) {
        __strong typeof(weakSelf) self = weakSelf;
        if (self.css_onTap) self.css_onTap(@{@"node" : node});
    }];
}

@end
