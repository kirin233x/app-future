import CommonCrypto
import CryptoKit
import Foundation
import Security

/// KRCryptoModule 的实现：AES-GCM（CryptoKit）、AES-CBC（CommonCrypto）、RSA（Security）、随机数。
/// 入参 / 出参都是 base64，返回 JSON 字符串 {ok, data} / {ok:false, message}。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）
@objcMembers
public final class KRCryptoHelper: NSObject {
    public static func call(_ method: String, params: [String: Any]) -> String {
        do {
            let out: Data
            switch method {
            case "aesEncrypt": out = try aes(encrypt: true, params)
            case "aesDecrypt": out = try aes(encrypt: false, params)
            case "rsaEncrypt": out = try rsaEncrypt(params)
            case "randomBytes":
                var bytes = Data(count: (params["size"] as? NSNumber)?.intValue ?? 16)
                let status = bytes.withUnsafeMutableBytes { SecRandomCopyBytes(kSecRandomDefault, $0.count, $0.baseAddress!) }
                guard status == errSecSuccess else { throw err("随机数生成失败") }
                out = bytes
            default: throw err("unknown method \(method)")
            }
            return json(["ok": true, "data": out.base64EncodedString()])
        } catch {
            return json(["ok": false, "message": "\(error)"])
        }
    }

    private static func b64(_ p: [String: Any], _ key: String) throws -> Data {
        guard let s = p[key] as? String, let d = Data(base64Encoded: s) else { throw err("参数 \(key) 不是合法 base64") }
        return d
    }

    private static func aes(encrypt: Bool, _ p: [String: Any]) throws -> Data {
        let key = try b64(p, "key"), iv = try b64(p, "iv"), data = try b64(p, "data")
        if (p["mode"] as? String) == "cbc" {
            return try cbc(encrypt: encrypt, key: key, iv: iv, data: data)
        }
        let symmetric = SymmetricKey(data: key)
        let nonce = try AES.GCM.Nonce(data: iv)
        if encrypt {
            let box = try AES.GCM.seal(data, using: symmetric, nonce: nonce)
            return box.ciphertext + box.tag        // 与 Android / 鸿蒙一致：密文 ‖ 16 字节 tag
        }
        guard data.count >= 16 else { throw err("密文长度不足") }
        let box = try AES.GCM.SealedBox(nonce: nonce, ciphertext: data.prefix(data.count - 16), tag: data.suffix(16))
        return try AES.GCM.open(box, using: symmetric)
    }

    private static func cbc(encrypt: Bool, key: Data, iv: Data, data: Data) throws -> Data {
        var out = Data(count: data.count + kCCBlockSizeAES128)
        var moved = 0
        let outCount = out.count
        let status = out.withUnsafeMutableBytes { outPtr in
            data.withUnsafeBytes { inPtr in
                key.withUnsafeBytes { keyPtr in
                    iv.withUnsafeBytes { ivPtr in
                        CCCrypt(CCOperation(encrypt ? kCCEncrypt : kCCDecrypt), CCAlgorithm(kCCAlgorithmAES), CCOptions(kCCOptionPKCS7Padding),
                                keyPtr.baseAddress, key.count, ivPtr.baseAddress, inPtr.baseAddress, data.count,
                                outPtr.baseAddress, outCount, &moved)
                    }
                }
            }
        }
        guard status == kCCSuccess else { throw err("AES-CBC 失败：\(status)") }
        return out.prefix(moved)
    }

    /// iOS 的 SecKeyCreateWithData 只接受 PKCS#1 RSAPublicKey，所以共享层同时传了 pkcs1
    private static func rsaEncrypt(_ p: [String: Any]) throws -> Data {
        let keyData = try b64(p, "pkcs1"), data = try b64(p, "data")
        let attrs: [String: Any] = [kSecAttrKeyType as String: kSecAttrKeyTypeRSA, kSecAttrKeyClass as String: kSecAttrKeyClassPublic]
        var error: Unmanaged<CFError>?
        guard let key = SecKeyCreateWithData(keyData as CFData, attrs as CFDictionary, &error) else {
            throw err("公钥无效：\(error?.takeRetainedValue().localizedDescription ?? "")")
        }
        guard let out = SecKeyCreateEncryptedData(key, .rsaEncryptionPKCS1, data as CFData, &error) else {
            throw err("RSA 加密失败：\(error?.takeRetainedValue().localizedDescription ?? "")")
        }
        return out as Data
    }

    private static func err(_ msg: String) -> NSError { NSError(domain: "KRCrypto", code: -1, userInfo: [NSLocalizedDescriptionKey: msg]) }

    private static func json(_ dict: [String: Any]) -> String {
        guard let d = try? JSONSerialization.data(withJSONObject: dict) else { return "{}" }
        return String(data: d, encoding: .utf8) ?? "{}"
    }
}
