import SwiftUI
import UIKit
import SankalpShared

struct ComposeHostView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentView: View {
    var body: some View {
        ComposeHostView()
            .onOpenURL { url in
                MainViewControllerKt.handleIosOAuthUrl(url: url.absoluteString)
            }
    }
}
