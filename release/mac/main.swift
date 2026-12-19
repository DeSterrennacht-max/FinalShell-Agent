import AppKit
import Foundation
import Darwin

umask(0o077)
let application=NSApplication.shared
application.setActivationPolicy(.regular)
let manager=Lifecycle(base:FileManager.default.homeDirectoryForCurrentUser.resolvingSymlinksInPath())
let source=Bundle.main.bundleURL.resolvingSymlinksInPath()
func message(_ title:String,_ detail:String,_ buttons:[String],caution:Bool=false) -> Int {
    application.activate(ignoringOtherApps:true)
    let a=NSAlert()
    a.messageText=title
    a.informativeText=detail
    a.alertStyle=caution ? .warning : .informational
    for title in buttons {a.addButton(withTitle:title)}
    if let cancel=buttons.firstIndex(where:{$0=="取消" || $0=="退出"}){a.buttons[cancel].keyEquivalent="\u{1b}"}
    return a.runModal().rawValue - NSApplication.ModalResponse.alertFirstButtonReturn.rawValue
}
func inform(_ heading:String,_ body:String){_=message(heading,body,["好"])}
func run() throws {
    let installed=manager.installed
    let same=source.path==manager.target.path
    let copy="原 FinalShell 程序保持不变。插件版和原版共用同一份资料，服务器列表和保存的密码都在。要用指纹登录的服务器，把连接的认证方法改成公钥，再按 ⇧⌘K 绑定 1Password 密钥。"
    let fallback="密钥绑定将保留，日后可从安装包恢复。服务器资料一直在原版 FinalShell 里，不受影响。"
    _=try manager.checkedVersion(source)
    let version=manager.label(source)
    let previous=try? manager.recent()
    let prior=previous.flatMap{(try? manager.checkedVersion($0)) != nil ? manager.label($0) : nil}
    if installed {_=try manager.checkedVersion(manager.target)}
    let current=installed ? manager.label(manager.target) : ""
    var options=[String]()
    if installed {
        options=["启动 FinalShell"]
        if !same {options.append("安装此版本")}
        if prior != nil {options.append("恢复上一版")}
        options.append("卸载并恢复原版")
    } else {
        options=["安装到我的应用程序"]
        if prior != nil {options.append("恢复已卸载版本")}
    }
    options.append("退出")
    let heading=installed ? "FinalShell Agent  ·  已安装 "+current : "安装 FinalShell Agent"
    let body=(same ? "当前打开的就是已安装的版本" : "此安装包为 "+version)+" · Apple 芯片 Mac\n\n"+copy
    let index=message(heading,body,options)
    guard options.indices.contains(index) else{return}
    switch options[index] {
    case "安装到我的应用程序","安装此版本":
        if installed && message("更新插件至 "+version+"？","当前已安装 "+current+"，将保留为可恢复的版本。",["取消","确认更新"],caution:true) != 1 {return}
        try manager.install(from:source)
        inform("已安装 FinalShell Agent","打开个人应用程序目录中的 FinalShell Agent 即可使用。\n\n"+copy+"\n\n解压出来的这份已经用不到了，可以把那个文件夹删掉，否则搜索时会出现两个同名程序。ZIP 请留着，日后恢复时用。")
    case "卸载并恢复原版":
        if message("卸载 FinalShell Agent？","将移出插件启动入口。原 FinalShell 可以直接使用。\n\n"+fallback,["取消","卸载并恢复"],caution:true)==1 {
            try manager.uninstall()
            inform("已卸载","插件入口已停用。可以继续使用原 FinalShell。"+fallback)
        }
    case "恢复上一版","恢复已卸载版本":
        if message("恢复插件 "+(prior ?? "")+"？","只恢复插件程序，不替换任何连接或绑定资料。",["取消","恢复"])==1 {
            try manager.restore()
            inform("恢复完成","请从个人应用程序目录重新打开 FinalShell Agent。")
        }
    case "启动 FinalShell":
        if NSWorkspace.shared.runningApplications.contains(where:{$0.bundleURL?.lastPathComponent.lowercased()=="finalshell.app"}) {
            throw Problem("请先正常退出原 FinalShell，以免两个实例互相影响。")
        }
        if !(try manager.shared()) {
            let detail="从这一版起，插件版直接使用原版 FinalShell 的资料。服务器列表、保存的密码、命令历史和快捷命令都是同一份，在任一边改动，两边都会看到。\n\n切换前会先把原版资料完整备份到插件资料目录下的 DataBackup 文件夹。插件版此前单独保存的连接列表会原样留存，不再使用。"
            if message("与原版 FinalShell 共用资料？",detail,["取消","备份并共用"],caution:true) != 1 {return}
            if let saved=try manager.share() {
                inform("已备份并切换","原版资料的备份在：\n"+saved.path+"\n\n接下来启动 FinalShell。")
            }
        }
        let client=try manager.clientPath()
        let proc=try manager.locked{() -> Process in
            _=try manager.checkedVersion(manager.target)
            return try manager.client(resources:manager.target.appendingPathComponent("Contents/Resources"),core:client)
        }
        try proc.run()
        application.hide(nil)
        // No background service is installed. The Java process owns the profile lock.
        let deadline=Date().addingTimeInterval(4)
        while proc.isRunning && Date()<deadline {RunLoop.current.run(until:Date().addingTimeInterval(0.12))}
        if !proc.isRunning && proc.terminationStatus != 0 {
            application.unhide(nil)
            throw Problem("客户端未能加载。请检查运行版本和绑定文件，原应用未被修改。")
        }
    default:return
    }
}
do{try run()}catch{inform("未完成操作",error.localizedDescription);exit(1)}
