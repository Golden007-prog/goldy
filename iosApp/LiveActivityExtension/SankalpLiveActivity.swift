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
                    .fill(
                        LinearGradient(
                            colors: [
                                Color(red: 0.22, green: 0.74, blue: 0.97),
                                Color(red: 0.51, green: 0.55, blue: 0.97),
                                Color(red: 0.98, green: 0.75, blue: 0.14)
                            ],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                    )
                    .frame(width: 12, height: 12)
                VStack(alignment: .leading, spacing: 2) {
                    Text(context.state.activeTrackName)
                        .font(.caption.bold())
                        .foregroundColor(.white)
                    Text(context.state.vernacularHint)
                        .font(.caption2)
                        .foregroundColor(Color(red: 0.80, green: 0.84, blue: 0.88))
                        .lineLimit(2)
                }
                Spacer()
                Text("\(context.state.closedRingsCount)/8")
                    .font(.caption.bold().monospacedDigit())
                    .foregroundColor(Color(red: 0.20, green: 0.83, blue: 0.60))
            }
            .padding(14)
            .activityBackgroundTint(Color(red: 0.024, green: 0.031, blue: 0.059))
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    Text(context.state.activeTrackName)
                        .font(.caption.bold())
                        .foregroundColor(.white)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    Text("\(context.state.closedRingsCount)/8")
                        .font(.caption.bold().monospacedDigit())
                        .foregroundColor(Color(red: 0.20, green: 0.83, blue: 0.60))
                }
                DynamicIslandExpandedRegion(.bottom) {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(context.state.vernacularHint)
                            .font(.caption2)
                            .foregroundColor(.white.opacity(0.92))
                            .lineLimit(2)
                        Capsule()
                            .fill(
                                LinearGradient(
                                    colors: [
                                        Color(red: 0.22, green: 0.74, blue: 0.97),
                                        Color(red: 0.51, green: 0.55, blue: 0.97),
                                        Color(red: 0.98, green: 0.75, blue: 0.14)
                                    ],
                                    startPoint: .leading,
                                    endPoint: .trailing
                                )
                            )
                            .frame(height: 2.5)
                    }
                }
            } compactLeading: {
                Image(systemName: "waveform.circle.fill")
                    .foregroundColor(Color(red: 0.22, green: 0.74, blue: 0.97))
            } compactTrailing: {
                Text("\(context.state.closedRingsCount)/8")
                    .font(.caption2.bold().monospacedDigit())
                    .foregroundColor(Color(red: 0.20, green: 0.83, blue: 0.60))
            } minimal: {
                Image(systemName: "waveform.circle.fill")
                    .foregroundColor(Color(red: 0.22, green: 0.74, blue: 0.97))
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
