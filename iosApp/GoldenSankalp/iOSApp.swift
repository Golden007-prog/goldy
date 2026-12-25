import SwiftUI

@main
struct GoldenSankalpAppEntry: App {
    var body: some Scene {
        WindowGroup {
            ContentView()
                .ignoresSafeArea(.all)
                .preferredColorScheme(.dark)
        }
    }
}
