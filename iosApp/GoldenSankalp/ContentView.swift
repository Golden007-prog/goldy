import SwiftUI
import UIKit
import SankalpShared

struct ComposeHostView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.installRustLocal(handler: GoldyRust.local)
        MainViewControllerKt.installRustExercises(handler: GoldyRust.exercise)
        MainViewControllerKt.installPrivateCheck { action in
            guard action == "open" || action == "stop" else { return "" }
            let name = action == "open" ? "GoldyOpenPrivateCheck" : "GoldyStopPrivateCheck"
            DispatchQueue.main.async {
                NotificationCenter.default.post(name: Notification.Name(name), object: nil)
            }
            return "ok"
        }
        MainViewControllerKt.installGoogleLogin(
            create: GoogleLoginStorage.create,
            read: GoogleLoginStorage.read,
            store: GoogleLoginStorage.store
        )
        return MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentView: View {
    @State private var showCheck = false
    var body: some View {
        ComposeHostView()
            .onReceive(NotificationCenter.default.publisher(for: Notification.Name("GoldyOpenPrivateCheck"))) { _ in
                if UIApplication.shared.applicationState == .active { showCheck = true }
            }
            .onReceive(NotificationCenter.default.publisher(for: Notification.Name("GoldyStopPrivateCheck"))) { _ in
                showCheck = false
            }
            .sheet(isPresented: $showCheck) { PrivateMicCheck() }
            .onOpenURL { url in
                showCheck = false
                MainViewControllerKt.handleIosOAuthUrl(url: url.absoluteString)
            }
    }
}
