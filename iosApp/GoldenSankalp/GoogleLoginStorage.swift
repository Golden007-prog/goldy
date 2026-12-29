import Foundation
import CryptoKit
import Security

/// Small platform adapter for the shared Supabase browser flow.
/// No credentials or account identifiers are recorded in logs or shared app-group storage.
enum GoogleLoginStorage {
    // Keychain items can outlive an uninstall. Scope each entry to this installation.
    private static let service: String = {
        let name = "goldy_keychain_installation"
        let defaults = UserDefaults.standard
        let id = defaults.string(forKey: name) ?? UUID().uuidString
        defaults.set(id, forKey: name)
        return "in.goldenskaraoke.sankalp.ios.auth." + id
    }()

    private static func encode(_ bytes: Data) -> String {
        bytes.base64EncodedString().replacingOccurrences(of: "=", with: "")
            .replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_")
    }

    static func create() -> String {
        var bytes = [UInt8](repeating: 0, count: 32)
        let status = bytes.withUnsafeMutableBytes { buffer in
            SecRandomCopyBytes(kSecRandomDefault, buffer.count, buffer.baseAddress!)
        }
        guard status == errSecSuccess else { return "" }
        let verifier = encode(Data(bytes))
        let challenge = encode(Data(SHA256.hash(data: Data(verifier.utf8))))
        return verifier + "|" + challenge
    }

    private static func query(_ slot: String) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: service,
         kSecAttrAccount as String: slot]
    }

    static func read(_ slot: String) -> String {
        var request = query(slot)
        request[kSecReturnData as String] = true
        request[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: CFTypeRef?
        guard SecItemCopyMatching(request as CFDictionary, &result) == errSecSuccess,
              let bytes = result as? Data else { return "" }
        return String(data: bytes, encoding: .utf8) ?? ""
    }

    static func store(_ slot: String, _ value: String) -> String {
        let request = query(slot)
        if value.isEmpty {
            let status = SecItemDelete(request as CFDictionary)
            return (status == errSecSuccess || status == errSecItemNotFound) ? "ok" : ""
        }
        let values: [String: Any] = [
            kSecValueData as String: Data(value.utf8),
            kSecAttrAccessible as String: kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        ]
        var status = SecItemUpdate(request as CFDictionary, values as CFDictionary)
        if status == errSecItemNotFound {
            let item = request.merging(values) { _, value in value }
            status = SecItemAdd(item as CFDictionary, nil)
        }
        return status == errSecSuccess ? "ok" : ""
    }
}
