import Foundation
import Virtualization
import Darwin

// This VM has no NIC, no persistent disk, no shared directory, no host control socket.
// The serial console is output only. The guest receives only its immutable boot inputs.
final class Exit: NSObject, VZVirtualMachineDelegate {
    func guestDidStop(_ virtualMachine: VZVirtualMachine) { print("VM_STOP"); exit(0) }
    func virtualMachine(_ virtualMachine: VZVirtualMachine, didStopWithError error: Error) {
        print("VM_ERROR \(error)");exit(2)
    }
}
guard VZVirtualMachine.isSupported, CommandLine.arguments.count == 3 else {
    print("Expected Linux Image and initrd on a supported Mac");exit(1)
}
setbuf(stdout,nil)
let config = VZVirtualMachineConfiguration()
let boot = VZLinuxBootLoader(kernelURL: URL(fileURLWithPath: CommandLine.arguments[1]))
boot.initialRamdiskURL = URL(fileURLWithPath: CommandLine.arguments[2])
boot.commandLine = "console=hvc0 rdinit=/init panic=1 quiet loglevel=4 ipv6.disable=1"
config.cpuCount = 4
config.memorySize = 4096 * 1024 * 1024
config.bootLoader = boot
config.entropyDevices = [VZVirtioEntropyDeviceConfiguration()]
let serial = VZVirtioConsoleDeviceSerialPortConfiguration()
serial.attachment = VZFileHandleSerialPortAttachment(fileHandleForReading:nil, fileHandleForWriting:FileHandle.standardOutput)
config.serialPorts = [serial]
guard config.networkDevices.isEmpty, config.directorySharingDevices.isEmpty, config.storageDevices.isEmpty,
      config.socketDevices.isEmpty else { fatalError("Unexpected host interface") }
try config.validate()
let observer=Exit()
let vm=VZVirtualMachine(configuration:config)
vm.delegate=observer
print("VM_START arm64, 4 GiB, network=0 shares=0 disks=0 sockets=0")
vm.start { r in
    if case .failure(let error) = r { print("VM_BOOT_FAILED \(error)");exit(3) }
}
DispatchQueue.main.asyncAfter(deadline:.now()+150) {
    print("VM_DEADLINE");exit(4)
}
dispatchMain()
