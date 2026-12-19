import Foundation
import Virtualization

// Host-side preflight only. No boot, restoration, or access to existing VM bundles.
// Use an empty work directory. Create an independent platform identity and a sparse disk.
guard VZVirtualMachine.isSupported else { fatalError("Virtualization unavailable") }
let restore = try await VZMacOSRestoreImage.latestSupported
guard restore.isSupported, let requirements = restore.mostFeaturefulSupportedConfiguration else {
    fatalError("No compatible restore image")
}
let parent = URL(fileURLWithPath:FileManager.default.currentDirectoryPath)
let folder = parent.appendingPathComponent("Preflight-" + UUID().uuidString)
try FileManager.default.createDirectory(at:folder, withIntermediateDirectories:false,
                                         attributes:[.posixPermissions:0o700])
let config = VZVirtualMachineConfiguration()
let platform = VZMacPlatformConfiguration()
platform.hardwareModel = requirements.hardwareModel
platform.machineIdentifier = VZMacMachineIdentifier()
platform.auxiliaryStorage = try VZMacAuxiliaryStorage(creatingStorageAt: folder.appendingPathComponent("AuxiliaryStorage"),
                                                      hardwareModel: platform.hardwareModel, options: [])
config.platform = platform
config.cpuCount = max(4,requirements.minimumSupportedCPUCount)
config.memorySize = max(8 * 1024 * 1024 * 1024, requirements.minimumSupportedMemorySize)
config.bootLoader = VZMacOSBootLoader()
let image = folder.appendingPathComponent("Blank.img")
guard FileManager.default.createFile(atPath:image.path, contents:nil, attributes:[.posixPermissions:0o600]) else {
    fatalError("Unable to create blank disk")
}
let fd = try FileHandle(forWritingTo:image)
try fd.truncate(atOffset:64 * 1024 * 1024 * 1024)
try fd.close()
let disk = try VZDiskImageStorageDeviceAttachment(url:image,readOnly:false)
config.storageDevices = [VZVirtioBlockDeviceConfiguration(attachment:disk)]
let display = VZMacGraphicsDeviceConfiguration()
display.displays = [VZMacGraphicsDisplayConfiguration(widthInPixels:1440,heightInPixels:900,pixelsPerInch:110)]
config.graphicsDevices = [display]
config.keyboards = [VZMacKeyboardConfiguration()]
config.pointingDevices = [VZMacTrackpadConfiguration()]
guard config.networkDevices.isEmpty, config.directorySharingDevices.isEmpty,
      config.socketDevices.isEmpty,config.serialPorts.isEmpty,config.usbControllers.isEmpty else {
    fatalError("Unexpected external interface")
}
try config.validate()
let _ = VZVirtualMachine(configuration:config)
print("VM_CONFIGURATION_VALID guest_build=\(restore.buildVersion) cpu=\(config.cpuCount) RAM_GiB=\(config.memorySize>>30)")
print("NIC=0 shares=0 sockets=0 serial=0 USB-controllers=0 blank-disk=1")
print("keyboard=VZMacKeyboardConfiguration pointing=VZMacTrackpadConfiguration")
print("No operating system installed or booted. No guest biometric result.")
