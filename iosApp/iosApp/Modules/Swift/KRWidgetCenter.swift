import Foundation
import WidgetKit

/// WidgetKit 只有 Swift 接口，KRWidgetModule 通过它保存内容并刷新小组件
@objcMembers
final class KRWidgetCenter: NSObject {
    /// 要和 CarWidget.swift、两个 .entitlements 里的一致
    private static let group = "group.com.carai.app"

    @objc(save:id:)
    static func save(_ json: String, id: String) {
        UserDefaults(suiteName: group)?.set(json, forKey: "widget.\(id)")
        WidgetCenter.shared.reloadTimelines(ofKind: id)
    }
}
