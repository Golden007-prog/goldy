import Foundation

enum GoldyRust {
    // Only the local exercise protocol is exposed to the practice surface.
    static func exercise(_ request: String) -> String? {
        let data = Data(request.utf8)
        guard data.count <= 8192,
              let body = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let op = body["op"] as? String,
              ["exercises", "exercise", "exercise_step", "exercise_link"].contains(op) else { return nil }
        var buffer = [UInt8](repeating: 0, count: 32_768)
        let count = data.withUnsafeBytes { src in
            buffer.withUnsafeMutableBufferPointer { dst in
                goldy_dispatch(src.bindMemory(to: UInt8.self).baseAddress, src.count, dst.baseAddress, dst.count)
            }
        }
        guard count > 0, count <= buffer.count else { return nil }
        return String(bytes: buffer.prefix(count), encoding: .utf8)
    }

    static func local(_ text: String, _ locale: String) -> String? {
        let now = Date()
        let body: [String: Any] = [
            "op": "local", "text": text, "locale": locale,
            "now_ms": Int64(now.timeIntervalSince1970 * 1000),
            "offset_minutes": TimeZone.current.secondsFromGMT(for: now) / 60
        ]
        let blocked = "Please finish this step yourself."
        guard let request = try? JSONSerialization.data(withJSONObject: body) else { return blocked }
        var bytes = [UInt8](repeating: 0, count: 16384)
        let count = request.withUnsafeBytes { src in
            bytes.withUnsafeMutableBufferPointer { dst in
                goldy_dispatch(src.bindMemory(to: UInt8.self).baseAddress, src.count, dst.baseAddress, dst.count)
            }
        }
        guard count > 0 && count <= bytes.count,
              let message = try? JSONSerialization.jsonObject(with: Data(bytes.prefix(count))) as? [String: Any],
              let result = message["result"] as? [String: Any],
              let outcome = result["decision"] as? String else { return blocked }
        if outcome == "stop" { return "__STOP__" }
        if outcome != "allow" { return blocked }
        return result["answer"] as? String
    }
}
