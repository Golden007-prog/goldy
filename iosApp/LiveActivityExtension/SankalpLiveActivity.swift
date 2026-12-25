import ActivityKit
import WidgetKit
import SwiftUI

struct SankalpHudAttributes: ActivityAttributes {
    public struct ContentState: Codable, Hashable {
        var activeTrackName: String
        var vernacularHint: String
        var closedRingsCount: Int
    }
    var userHandle: String
}

struct SankalpLiveActivityWidget: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: SankalpHudAttributes.self) { context in
            HStack(spacing: 12) {
                Circle()
                    .fill(Color(red: 0.19, green: 0.53, blue: 1.0))
                    .frame(width: 10, height: 10)
                VStack(alignment: .leading, spacing: 2) {
                    Text(context.state.activeTrackName)
                        .font(.caption.bold())
                        .foregroundColor(.white)
                    Text(context.state.vernacularHint)
                        .font(.caption2)
                        .foregroundColor(.gray)
                }
                Spacer()
                Text("\(context.state.closedRingsCount)/8")
                    .font(.caption.bold())
                    .foregroundColor(Color(red: 0.06, green: 0.73, blue: 0.51))
            }
            .padding(12)
            .activityBackgroundTint(Color(red: 0.04, green: 0.06, blue: 0.10))
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    Text(context.state.activeTrackName)
                        .font(.caption.bold())
                        .foregroundColor(.white)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    Text("\(context.state.closedRingsCount)/8")
                        .font(.caption.bold())
                        .foregroundColor(Color(red: 0.06, green: 0.73, blue: 0.51))
                }
                DynamicIslandExpandedRegion(.bottom) {
                    Text(context.state.vernacularHint)
                        .font(.caption2)
                        .foregroundColor(.white.opacity(0.85))
                }
            } compactLeading: {
                Image(systemName: "waveform.circle.fill")
                    .foregroundColor(Color(red: 0.19, green: 0.53, blue: 1.0))
            } compactTrailing: {
                Text("\(context.state.closedRingsCount)/8")
                    .font(.caption2.bold())
                    .foregroundColor(Color(red: 0.06, green: 0.73, blue: 0.51))
            } minimal: {
                Image(systemName: "waveform.circle.fill")
                    .foregroundColor(Color(red: 0.19, green: 0.53, blue: 1.0))
            }
        }
    }
}

@main
struct SankalpLiveActivityBundle: WidgetBundle {
    var body: some Widget {
        SankalpLiveActivityWidget()
    }
}
