#import "KRCrashPage.h"
#import "KRSystemModule.h"

@implementation KRCrashPage {
    NSString *_text;
}

+ (void)presentWithText:(NSString *)text {
    KRCrashPage *page = [KRCrashPage new];
    page->_text = [text copy];
    [KRSystemModule.topController presentViewController:page animated:YES completion:nil];
}

- (void)viewDidLoad {
    [super viewDidLoad];
    self.view.backgroundColor = UIColor.systemBackgroundColor;

    UILabel *title = [UILabel new];
    title.text = @"上次运行崩溃了";
    title.font = [UIFont preferredFontForTextStyle:UIFontTextStyleHeadline];
    title.textAlignment = NSTextAlignmentCenter;

    UITextView *trace = [UITextView new];
    trace.text = _text;
    trace.editable = NO;
    trace.font = [UIFont monospacedSystemFontOfSize:11 weight:UIFontWeightRegular];
    trace.backgroundColor = UIColor.secondarySystemBackgroundColor;
    trace.layer.cornerRadius = 12;
    trace.textContainerInset = UIEdgeInsetsMake(12, 8, 12, 8);

    UIStackView *stack = [[UIStackView alloc] initWithArrangedSubviews:@[
        title, trace, [self button:@"复制堆栈" action:@selector(copyText)], [self button:@"关闭" action:@selector(close)],
    ]];
    stack.axis = UILayoutConstraintAxisVertical;
    stack.spacing = 12;
    stack.translatesAutoresizingMaskIntoConstraints = NO;
    [self.view addSubview:stack];
    UILayoutGuide *safe = self.view.safeAreaLayoutGuide;
    [NSLayoutConstraint activateConstraints:@[
        [stack.topAnchor constraintEqualToAnchor:safe.topAnchor constant:20],
        [stack.bottomAnchor constraintEqualToAnchor:safe.bottomAnchor constant:-20],
        [stack.leadingAnchor constraintEqualToAnchor:safe.leadingAnchor constant:20],
        [stack.trailingAnchor constraintEqualToAnchor:safe.trailingAnchor constant:-20],
    ]];
}

- (UIButton *)button:(NSString *)label action:(SEL)action {
    UIButton *b = [UIButton buttonWithType:UIButtonTypeSystem];
    [b setTitle:label forState:UIControlStateNormal];
    b.titleLabel.font = [UIFont systemFontOfSize:16 weight:UIFontWeightMedium];
    [b addTarget:self action:action forControlEvents:UIControlEventTouchUpInside];
    [b.heightAnchor constraintEqualToConstant:44].active = YES;
    return b;
}

- (void)copyText { UIPasteboard.generalPasteboard.string = _text; }

- (void)close { [self dismissViewControllerAnimated:YES completion:nil]; }

@end
