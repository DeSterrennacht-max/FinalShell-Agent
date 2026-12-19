import AppKit

// Read-only. Never foreground the password manager or answer a system dialog.
@_cdecl("Java_fsagent_Approval_frontmost")
public func frontmost(_ env: UnsafeMutableRawPointer?, _ type: UnsafeMutableRawPointer?) -> Int32 {
    guard let front=NSWorkspace.shared.frontmostApplication else {return 0}
    return front.processIdentifier == ProcessInfo.processInfo.processIdentifier ? 1 : 0
}
