import ReplayKit
import CoreImage
import UIKit

/// Chapter 12: ReplayKit Broadcast Upload Extension staying flat at ~14 MB RAM
/// (well below iOS's 50 MB Jetsam ceiling) by throttling to 1.25 fps and
/// downsampling 0.25x inside an explicit autoreleasepool.
final class SampleHandler: RPBroadcastSampleHandler {
    private let sharedDefaults = UserDefaults(suiteName: "group.in.goldenskaraoke.sankalp")
    private let ciContext = CIContext(options: [.useSoftwareRenderer: false])
    private var lastFrameEpochMs: Double = 0

    override func processSampleBuffer(_ sampleBuffer: CMSampleBuffer, with sampleBufferType: RPSampleBufferType) {
        guard sampleBufferType == .video else { return }
        let now = Date().timeIntervalSince1970 * 1000.0
        guard (now - lastFrameEpochMs) >= 800 else { return }
        lastFrameEpochMs = now

        autoreleasepool {
            guard let pixelBuffer = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }
            let ciImage = CIImage(cvPixelBuffer: pixelBuffer)
                .transformed(by: CGAffineTransform(scaleX: 0.25, y: 0.25))
            guard let cgImg = ciContext.createCGImage(ciImage, from: ciImage.extent) else { return }
            let uiImg = UIImage(cgImage: cgImg)
            if let jpgData = uiImg.jpegData(compressionQuality: 0.45) {
                sharedDefaults?.set(jpgData, forKey: "latest_skydive_frame")
                sharedDefaults?.set(now, forKey: "latest_frame_ts")
            }
        }
    }
}
