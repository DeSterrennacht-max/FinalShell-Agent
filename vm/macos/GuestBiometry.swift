import Foundation
import LocalAuthentication
import Darwin

// Guest-only readiness check. Never asks for a fingerprint or allows a password fallback.
// It does not launch an application, open an agent socket or read any account data.
func isVirtualMac() -> Bool {
    var length = 0
    guard sysctlbyname("hw.model", nil, &length, nil, 0) == 0, length > 1, length < 256 else {
        return false
    }
    var model = [CChar](repeating: 0, count: length)
    guard sysctlbyname("hw.model", &model, &length, nil, 0) == 0 else { return false }
    return String(decoding: model.prefix(while: { $0 != 0 }).map { UInt8(bitPattern:$0) },
                  as: UTF8.self).hasPrefix("VirtualMac")
}

guard isVirtualMac() else {
    print("REFUSED_NOT_A_MAC_GUEST")
    exit(75)
}
let context = LAContext()
var error: NSError?
let usable = context.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: &error)
if usable && context.biometryType == .touchID {
    print("GUEST_TOUCH_ID_READY_NOT_AUTHENTICATED")
    exit(0)
}
if let error = error as? LAError {
    switch error.code {
    case .biometryNotAvailable: print("GUEST_BIOMETRY_UNAVAILABLE")
    case .biometryNotEnrolled: print("GUEST_BIOMETRY_NOT_ENROLLED")
    case .biometryLockout: print("GUEST_BIOMETRY_LOCKED")
    default: print("GUEST_BIOMETRY_OTHER_ERROR")
    }
} else {
    print("GUEST_NO_VERIFIED_TOUCH_ID")
}
exit(77)
