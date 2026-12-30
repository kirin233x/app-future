import Lottie
import UIKit

/// lottie-ios 是 Swift 库，KRLottieView（ObjC）通过它播放
@objcMembers
public final class KRLottiePlayer: UIView {
    public var onFinish: (() -> Void)?
    public var onError: ((String) -> Void)?
    public var loop = false {
        didSet { player.loopMode = loop ? .loop : .playOnce }
    }
    public var speed: CGFloat = 1 {
        didSet { player.animationSpeed = speed }
    }
    /// 0...1 停在这一帧；负数表示不指定
    public var progress: CGFloat = -1
    public var playing = false

    private let player = LottieAnimationView()
    private var source = ""

    public override init(frame: CGRect) {
        super.init(frame: frame)
        player.contentMode = .scaleAspectFit
        player.backgroundBehavior = .pauseAndRestore
        player.loopMode = .playOnce
        player.frame = bounds
        player.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        addSubview(player)
    }

    @available(*, unavailable)
    public required init?(coder: NSCoder) { fatalError("init(coder:) 未使用") }

    /// 安装包里的相对路径，或本地绝对路径
    public func load(_ path: String) {
        source = path
        let file = path.hasPrefix("/") ? path : (Bundle.main.resourcePath ?? "") + "/" + path
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            let result = Result { try LottieAnimation.from(data: Data(contentsOf: URL(fileURLWithPath: file))) }
            DispatchQueue.main.async {
                guard let self, self.source == path else { return }
                switch result {
                case .success(let animation):
                    self.player.animation = animation
                    self.apply()
                case .failure(let error):
                    self.onError?(String(describing: error))
                }
            }
        }
    }

    /// 属性设置完后调用一次
    public func apply() {
        guard player.animation != nil else { return }
        if progress >= 0 {
            player.currentProgress = progress
        } else if !playing {
            player.pause()
        } else if !player.isAnimationPlaying {
            // 暂停过就接着播，播完的从头开始
            player.play { [weak self] finished in
                if finished { self?.onFinish?() }
            }
        }
    }
}
