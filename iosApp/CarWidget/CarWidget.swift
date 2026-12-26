import SwiftUI
import WidgetKit

/// 桌面小组件，运行在单独的进程里。不加载共享层，只读 App 存进 App Group 的内容，见 docs/modules/widget.md
struct WidgetContent: Codable, TimelineEntry {
    var date = Date()
    var title = ""
    var value = ""
    var unit = ""
    var progress = -1
    var progressText = ""
    var status = ""
    var footer = ""
    var hint = ""
    var link = ""

    private enum CodingKeys: String, CodingKey { case title, value, unit, progress, progressText, status, footer, hint, link }

    static func load(_ id: String) -> WidgetContent {
        let json = UserDefaults(suiteName: "group.com.carai.app")?.string(forKey: "widget.\(id)")
        let saved = json.flatMap { try? JSONDecoder().decode(WidgetContent.self, from: Data($0.utf8)) }
        return saved ?? WidgetContent(hint: "打开 App 查看车况")
    }

    /// 添加小组件时的预览
    static let sample = WidgetContent(title: "我的座驾", value: "486", unit: "km", progress: 72, progressText: "72%", status: "已上锁", footer: "更新于 10:32")
}

struct ContentProvider: TimelineProvider {
    let id: String

    func placeholder(in context: Context) -> WidgetContent { .sample }

    func getSnapshot(in context: Context, completion: @escaping (WidgetContent) -> Void) {
        completion(context.isPreview ? .sample : .load(id))
    }

    /// 只有一份内容；App 写入新内容后会主动刷新，不用定时
    func getTimeline(in context: Context, completion: @escaping (Timeline<WidgetContent>) -> Void) {
        completion(Timeline(entries: [.load(id)], policy: .never))
    }
}

struct ContentView: View {
    let content: WidgetContent

    var body: some View {
        Group {
            if content.title.isEmpty {
                Text(content.hint).font(.system(size: 14)).foregroundColor(.secondary).multilineTextAlignment(.center)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                filled
            }
        }
        .widgetURL(URL(string: content.link))
        .modifier(WidgetBackground())
    }

    private var filled: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 6) {
                Text(content.title).font(.system(size: 14, weight: .bold)).lineLimit(1)
                Spacer(minLength: 0)
                Text(content.status).font(.system(size: 12)).foregroundColor(.secondary).lineLimit(1).layoutPriority(1)
            }
            Spacer(minLength: 0)
            HStack(alignment: .firstTextBaseline, spacing: 4) {
                Text(content.value).font(.system(size: 32, weight: .bold)).lineLimit(1).minimumScaleFactor(0.7)
                Text(content.unit).font(.system(size: 13)).foregroundColor(.secondary)
            }
            Spacer(minLength: 0)
            if content.progress >= 0 {
                HStack(spacing: 8) {
                    ProgressView(value: Double(min(content.progress, 100)), total: 100)
                    Text(content.progressText).font(.system(size: 13))
                }
            }
            Text(content.footer).font(.system(size: 11)).foregroundColor(.secondary).lineLimit(1)
        }
    }
}

/// iOS 17 起系统要求用 containerBackground，边距也由系统加
private struct WidgetBackground: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOSApplicationExtension 17.0, *) {
            content.containerBackground(for: .widget) { Color(.systemBackground) }
        } else {
            content.padding(14).background(Color(.systemBackground))
        }
    }
}

struct VehicleWidget: Widget {
    /// 和共享层 VehicleWidget.ID 一致
    private let id = "vehicle"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: id, provider: ContentProvider(id: id)) { ContentView(content: $0) }
            .configurationDisplayName("车况")
            .description("续航、电量和车锁状态")
            .supportedFamilies([.systemSmall, .systemMedium])
    }
}

@main
struct CarWidgets: WidgetBundle {
    var body: some Widget { VehicleWidget() }
}
