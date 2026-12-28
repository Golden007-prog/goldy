import AVFoundation
import Combine
import Darwin
import SwiftUI
import UIKit

/// One foreground take. The audio tap only copies samples into this bounded
/// allocation. It owns no UI state and never waits for the main thread.
private final class CheckSamples: @unchecked Sendable {
    static let seconds = 4
    private let mono: AVAudioPCMBuffer
    private let lock = NSLock()
    private var closed = false

    init?(_ source: AVAudioFormat) {
        guard source.sampleRate.isFinite, (8_000...96_000).contains(source.sampleRate),
              source.commonFormat == .pcmFormatFloat32, !source.isInterleaved,
              (1...2).contains(source.channelCount),
              let format = AVAudioFormat(standardFormatWithSampleRate: source.sampleRate, channels: 1),
              let buffer = AVAudioPCMBuffer(pcmFormat: format,
                    frameCapacity: AVAudioFrameCount(source.sampleRate * Double(Self.seconds))) else { return nil }
        mono = buffer
    }

    func install(on node: AVAudioInputNode) {
        node.installTap(onBus: 0, bufferSize: 1024, format: nil) { [weak self] buffer, _ in
            self?.append(buffer)
        }
    }

    private func append(_ input: AVAudioPCMBuffer) {
        guard lock.try() else { return }
        defer { lock.unlock() }
        guard !closed else { return }
        guard input.format.sampleRate == mono.format.sampleRate, !input.format.isInterleaved,
              (1...2).contains(input.format.channelCount),
              let channels = input.floatChannelData, let samples = mono.floatChannelData?.pointee else {
            erase()
            return
        }
        let count = min(input.frameLength, mono.frameCapacity - mono.frameLength)
        guard count > 0 else { return }
        let dest = samples.advanced(by: Int(mono.frameLength))
        if input.format.channelCount == 1 {
            dest.update(from: channels[0], count: Int(count))
        } else {
            for i in 0..<Int(count) { dest[i] = (channels[0][i] + channels[1][i]) * 0.5 }
        }
        mono.frameLength += count
    }

    private func erase() {
        closed = true
        if let samples = mono.floatChannelData?.pointee {
            let bytes = Int(mono.frameCapacity) * MemoryLayout<Float>.stride
            _ = memset_s(samples, bytes, 0, bytes)
        }
        mono.frameLength = 0
    }

    // Close the tap before conversion. Only an explicitly completed take
    // enters Rust. It returns a level hint and clears the PCM before returning.
    func close(evaluate: Bool) -> Int32 {
        lock.lock()
        defer { erase(); lock.unlock() }
        guard evaluate, !closed, mono.frameLength > 0,
              let format = AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: 16_000,
                                         channels: 1, interleaved: false),
              let converter = AVAudioConverter(from: mono.format, to: format),
              let output = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(16_000 * Self.seconds)),
              let pcm = output.int16ChannelData?.pointee else { return 0 }
        defer {
            let bytes = Int(output.frameCapacity) * MemoryLayout<Int16>.stride
            _ = memset_s(pcm, bytes, 0, bytes)
        }
        var supplied = false
        var error: NSError?
        let status = converter.convert(to: output, error: &error) { [mono] _, state in
            if supplied {
                state.pointee = .endOfStream
                return nil
            }
            supplied = true
            state.pointee = .haveData
            return mono
        }
        guard status != .error, error == nil, output.frameLength > 0 else { return 0 }
        return goldy_microphone_check(pcm, Int(output.frameLength))
    }

    deinit { erase() }
}

@MainActor
private final class PrivateRecorder: ObservableObject {
    @Published private(set) var recording = false
    @Published private(set) var denied = false
    @Published private(set) var feedback = ""
    private let session = AVAudioSession.sharedInstance()
    private var engine: AVAudioEngine?
    private var samples: CheckSamples?
    private var deadline: Task<Void, Never>?
    private var prior: (AVAudioSession.Category, AVAudioSession.Mode, AVAudioSession.CategoryOptions)?

    private var canRecord: Bool {
        UIApplication.shared.applicationState == .active && session.recordPermission == .granted &&
            !session.isOtherAudioPlaying && !session.secondaryAudioShouldBeSilencedHint
    }

    func start() {
        guard !recording, UIApplication.shared.applicationState == .active else { return }
        denied = false
        switch session.recordPermission {
        case .undetermined:
            feedback = "Allow microphone access, then tap Start check again."
            // Permission can never start a recording by itself.
            session.requestRecordPermission { [weak self] allowed in
                Task { @MainActor in
                    if !allowed { self?.showDenied() }
                }
            }
            return
        case .granted: break
        default: showDenied(); return
        }
        guard canRecord else {
            feedback = "Pause other audio or finish your call, then tap Start check."
            return
        }
        do {
            let previous = (session.category, session.mode, session.categoryOptions)
            try session.setCategory(.record, mode: .measurement)
            prior = previous
            try session.setActive(true)
            guard session.isInputAvailable, canRecord else { unavailable(); return }
            let recorder = AVAudioEngine()
            let input = recorder.inputNode
            guard let take = CheckSamples(input.outputFormat(forBus: 0)) else { unavailable(); return }
            engine = recorder
            samples = take
            take.install(on: input)
            recorder.prepare()
            try recorder.start()
            guard recorder.isRunning, canRecord else { unavailable(); return }
            recording = true
            feedback = "Listening. Say “Hey Goldy” once."
            deadline = Task { [weak self] in
                for _ in 0..<(CheckSamples.seconds * 10) {
                    do { try await Task.sleep(nanoseconds: 100_000_000) } catch { return }
                    guard !Task.isCancelled, let self, self.recording else { return }
                    guard self.canRecord, self.session.category == .record, self.engine?.isRunning == true else {
                        self.cancel()
                        return
                    }
                }
                if !Task.isCancelled { self?.finish() }
            }
        } catch { unavailable() }
    }

    private func showDenied() {
        denied = true
        feedback = "Allow Microphone for Goldy in Settings. Return here and tap Start check."
    }

    private func unavailable() {
        _ = stop(evaluate: false)
        feedback = "The microphone is unavailable. Close other audio apps and try again."
    }

    private func stop(evaluate: Bool) -> Int32 {
        deadline?.cancel()
        deadline = nil
        recording = false
        if let engine {
            engine.inputNode.removeTap(onBus: 0)
            engine.stop()
            self.engine = nil
        }
        let result = samples?.close(evaluate: evaluate && canRecord) ?? 0
        samples = nil
        if let prior, session.category == .record {
            try? session.setActive(false)
            try? session.setCategory(prior.0, mode: prior.1, options: prior.2)
        }
        prior = nil
        return result
    }

    func cancel() {
        guard recording || engine != nil else { return }
        _ = stop(evaluate: false)
        feedback = "Check stopped. Tap Start check when you’re ready."
    }

    func finish() {
        guard recording, canRecord, session.category == .record, engine?.isRunning == true else {
            cancel()
            return
        }
        switch stop(evaluate: true) {
        case 1: feedback = "Too quiet. Move a little closer and speak normally."
        case 2: feedback = "The sound clipped. Move the phone a little farther away."
        case 3: feedback = "The phrase was too short. Wait for Listening, then say the whole phrase."
        case 4: feedback = "There may be room noise. Move away from fans or a TV and try again."
        case 5: feedback = "The microphone level looks usable."
        case 6: feedback = "Voices may have overlapped. Try again when the room is quiet."
        default: feedback = "Check interrupted. Tap Start check to try again."
        }
    }
}

@MainActor
struct PrivateMicCheck: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var phase
    @StateObject private var check = PrivateRecorder()
    @AccessibilityFocusState private var feedbackFocused: Bool

    private func close() {
        check.cancel()
        dismiss()
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    Text("This checks sound levels only. It can’t identify you or run commands. Audio stays in memory on this device and is discarded.")
                    Text("Tap Start check. Wait for Listening, then say “Hey Goldy” once. The check ends after four seconds.")
                    if !check.feedback.isEmpty {
                        Text(check.feedback).font(.headline).accessibilityAddTraits(.isHeader)
                            .accessibilityFocused($feedbackFocused)
                    }
                    if check.recording {
                        Button("Finish check") { check.finish() }.buttonStyle(.borderedProminent)
                        Button("Stop and discard") { check.cancel() }.buttonStyle(.bordered)
                    } else {
                        Button("Start check") { if phase == .active { check.start() } }
                            .buttonStyle(.borderedProminent)
                        if check.denied, let url = URL(string: UIApplication.openSettingsURLString) {
                            Button("Open Settings") { UIApplication.shared.open(url) }.buttonStyle(.bordered)
                        }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .controlSize(.large)
                .padding(24)
            }
            .navigationTitle("Private microphone check")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close", action: close) } }
        }
        .accessibilityAction(.escape) { close() }
        .onChange(of: check.feedback) { feedbackFocused = !check.recording && !$0.isEmpty }
        .onDisappear { check.cancel() }
        .onChange(of: phase) { if $0 != .active { check.cancel() } }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.willResignActiveNotification)) { _ in check.cancel() }
        .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.interruptionNotification)
            .receive(on: DispatchQueue.main)) { _ in check.cancel() }
        .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.mediaServicesWereLostNotification)
            .receive(on: DispatchQueue.main)) { _ in check.cancel() }
        .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.routeChangeNotification)
            .receive(on: DispatchQueue.main)) { event in
                if (event.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt) != AVAudioSession.RouteChangeReason.categoryChange.rawValue {
                    check.cancel()
                }
            }
        .onReceive(NotificationCenter.default.publisher(for: Notification.Name("GoldyStopPrivateCheck"))) { _ in close() }
    }
}
