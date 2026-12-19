import Foundation
import Security
import CryptoKit
import Darwin

struct Problem: LocalizedError {
    let text: String
    init(_ text: String) {self.text=text}
    var errorDescription: String? {text}
}
struct Lifecycle {
    static let bundleID = "local.fsagent.manager"
    static let appName = "FinalShell Agent.app"
    let base: URL
    let fm = FileManager.default
    var apps: URL { base.appendingPathComponent("Applications") }
    var target: URL { apps.appendingPathComponent(Self.appName) }
    var state: URL { base.appendingPathComponent("Library/Application Support/FinalShellAgent") }
    var backups: URL { state.appendingPathComponent(".Recovery.noindex") }
    var profile: URL { state.appendingPathComponent("Profile") }
    // The original client's own data, and the place where the plugin client looks for its data.
    var original: URL { base.appendingPathComponent("Library/FinalShell") }
    var linked: URL { profile.appendingPathComponent("Library/FinalShell") }
    var installed: Bool { exists(target) }

    func exists(_ url:URL) -> Bool {
        var meta = stat()
        return lstat(url.path,&meta) == 0
    }
    // Never follow a redirect in the installation path, including a broken symlink.
    func requireDirectory(_ url: URL) throws {
        var st = stat()
        guard lstat(url.path,&st)==0, (st.st_mode & S_IFMT)==S_IFDIR,
              st.st_uid==getuid(),url.resolvingSymlinksInPath().path==url.path else {
            throw Problem("目录不存在、所有者不符或含符号链接，已停止。")
        }
    }
    func ensure(_ url: URL) throws {
        if !exists(url) {
            guard mkdir(url.path,0o700)==0 else { throw Problem("无法创建专用目录。") }
        }
        try requireDirectory(url)
    }
    func prepare() throws {
        guard getuid() != 0 else { throw Problem("请使用普通用户安装。") }
        try requireDirectory(base)
        for path in [apps,base.appendingPathComponent("Library"),
                     base.appendingPathComponent("Library/Application Support"),state,backups,profile] {
            try ensure(path)
        }
    }
    func locked<T>(_ body:() throws -> T) throws -> T {
        try prepare()
        let fd = Darwin.open(state.appendingPathComponent("running.lock").path,O_RDWR|O_NOFOLLOW|O_CREAT,0o600)
        guard fd >= 0 else {throw Problem("无法安全锁定安装目录。")}
        defer { Darwin.close(fd) }
        var meta=stat()
        guard fstat(fd,&meta)==0,meta.st_uid==getuid(),(meta.st_mode & S_IFMT)==S_IFREG,
              meta.st_nlink==1,lockf(fd,F_TLOCK,0)==0 else {
            throw Problem("请先退出插件版 FinalShell，再进行安装、卸载或恢复。")
        }
        return try body()
    }
    func checkedVersion(_ app: URL) throws -> String {
        try requireDirectory(app)
        let plist=app.appendingPathComponent("Contents/Info.plist")
        guard let obj = NSDictionary(contentsOf:plist),
              obj["CFBundleIdentifier"] as? String==Self.bundleID,
              obj["FSAgentProduct"] as? String=="FSAgent.local.v1",
              let version=obj["CFBundleShortVersionString"] as? String else {
            throw Problem("目标位置不是本插件，已停止，不会覆盖。")
        }
        var code: SecStaticCode?
        guard SecStaticCodeCreateWithPath(app as CFURL,[],&code)==errSecSuccess, let code,
              SecStaticCodeCheckValidity(code,SecCSFlags(rawValue:kSecCSStrictValidate),nil)==errSecSuccess else {
            throw Problem("插件包签名或完整性校验失败，未替换当前版本。")
        }
        return version
    }
    // Text for dialogs. The short version alone cannot tell two builds apart.
    func label(_ app: URL) -> String {
        guard let obj = NSDictionary(contentsOf:app.appendingPathComponent("Contents/Info.plist")),
              let version = obj["CFBundleShortVersionString"] as? String,
              let build = obj["CFBundleVersion"] as? String else { return "未知版本" }
        return version+"（构建 "+build+"）"
    }
    func slot() throws -> URL {
        let id=String(format:"%020lld-",Int64(Date().timeIntervalSince1970*1000000))+UUID().uuidString
        let folder=backups.appendingPathComponent(id)
        try ensure(folder)
        return folder.appendingPathComponent(Self.appName)
    }
    func recent() throws -> URL? {
        if !exists(backups){return nil}
        try requireDirectory(backups)
        for name in try fm.contentsOfDirectory(atPath:backups.path).sorted(by:>) {
            guard name.range(of:"^[0-9]{20}-[A-F0-9-]{36}$",options:.regularExpression) != nil else { continue }
            let folder=backups.appendingPathComponent(name)
            try requireDirectory(folder)
            let app=folder.appendingPathComponent(Self.appName)
            if exists(app) {return app}
        }
        return nil
    }
    private func move(_ a:URL,_ b:URL,swap:Bool) throws {
        let flags = swap ? RENAME_SWAP : RENAME_EXCL
        guard renamex_np(a.path,b.path,UInt32(flags))==0 else {
            throw Problem("系统未能原子切换插件。请确认目录位于同一个本地磁盘，且有写入权限。")
        }
    }
    private func activate(_ staged:URL) throws {
        _=try checkedVersion(staged)
        let hasOld=installed
        if hasOld { _=try checkedVersion(target) }
        try move(staged,target,swap:hasOld)
        do { _=try checkedVersion(target) }
        catch { try move(target,staged,swap:hasOld);throw error }
    }
    func install(from source:URL) throws {
        try locked {
            guard source.path != target.path else {throw Problem("当前已是安装版。")}
            _=try checkedVersion(source)
            if installed {_=try checkedVersion(target)}
            // Earlier versions left their empty staging folder behind. rmdir only removes empty ones.
            for name in try fm.contentsOfDirectory(atPath:state.path) where name.hasPrefix(".prepare-") {
                _=rmdir(state.appendingPathComponent(name).path)
            }
            // Copy completely outside the active path, then use an atomic rename.
            let staging=state.appendingPathComponent(".prepare-"+UUID().uuidString)
            try ensure(staging)
            defer { try? fm.removeItem(at:staging) }
            let pending=staging.appendingPathComponent(Self.appName)
            try fm.copyItem(at:source,to:pending)
            _=try checkedVersion(pending)
            let staged=try slot()
            try move(pending,staged,swap:false)
            try activate(staged)
        }
    }
    func uninstall() throws {
        try locked {
            if !installed { return }
            _=try checkedVersion(target)
            try move(target,try slot(),swap:false)
        }
    }
    func restore() throws {
        try locked {
            guard let old=try recent() else { throw Problem("没有可恢复的插件版本。") }
            try activate(old)
        }
    }
    /// Whether the plugin client already uses the original client's data.
    func shared() throws -> Bool {
        var meta=stat()
        guard lstat(linked.path,&meta)==0, (meta.st_mode & S_IFMT)==S_IFLNK else { return false }
        guard (try? fm.destinationOfSymbolicLink(atPath:linked.path))==original.path else {
            throw Problem("插件的资料入口指向了其他位置，已停止。")
        }
        return true
    }
    /// Makes the plugin client use the original client's data, so both show one list.
    /// First copies that data aside. A separate list kept by earlier versions is set aside, not deleted.
    /// Returns the folder holding the copy, or nil when nothing had to change.
    @discardableResult func share() throws -> URL? {
        try locked {
            if try shared() { return nil }
            try ensure(original)
            let library=profile.appendingPathComponent("Library")
            try ensure(library)
            let clock=DateFormatter()
            clock.locale=Locale(identifier:"en_US_POSIX")
            clock.dateFormat="yyyyMMdd-HHmmss"
            let stamp=clock.string(from:Date())
            var copy:URL?
            // Downloaded installers and scratch files are not part of the user's records.
            let records=try fm.contentsOfDirectory(atPath:original.path).filter{!["update","temp"].contains($0)}
            if !records.isEmpty {
                let folder=state.appendingPathComponent("DataBackup-"+stamp)
                guard !exists(folder) else { throw Problem("备份目录已存在，请稍后再试。") }
                try ensure(folder)
                for name in records {
                    try fm.copyItem(at:original.appendingPathComponent(name),to:folder.appendingPathComponent(name))
                }
                copy=folder
            }
            if exists(linked) {
                try requireDirectory(linked)
                try move(linked,library.appendingPathComponent("FinalShell.standalone-"+stamp),swap:false)
            }
            guard symlink(original.path,linked.path)==0, try shared() else { throw Problem("无法建立资料入口。") }
            return copy
        }
    }
    func clientPath() throws -> URL {
        try checkedClient(at:URL(fileURLWithPath:"/Applications/FinalShell.app/Contents/app",isDirectory:true))
    }
    func checkedClient(at input:URL) throws -> URL {
        let names=["finalshell.jar":"0454247139b3355d603b5039f19aca5b2300aa8841108e1e2696272d04cbe3b1",
                   "lib-run/bcprov.jar":"ad3ae628f4459a8fecb5c1a142b5525ce5118817414f97efd92f5448a69180ff"]
        for (name,pin) in names {
            let file=input.appendingPathComponent(name)
            guard file.resolvingSymlinksInPath().path==file.path,
                  let data=try? Data(contentsOf:file,options:[.mappedIfSafe]),
                  SHA256.hash(data:data).map({String(format:"%02x",$0)}).joined()==pin else{
                throw Problem("没有找到经过验证的 FinalShell 核心文件。需要兼容的 Apple 芯片版本，原应用未修改。")
            }
        }
        return input.appendingPathComponent("finalshell.jar")
    }
    func client(resources:URL,core:URL) throws -> Process {
        let tmp=state.appendingPathComponent("Temp")
        try ensure(tmp)
        let proc=Process()
        let plugin=resources.appendingPathComponent("FSAgent.jar")
        let jars=[plugin, resources.appendingPathComponent("asm-9.8.jar"),
                  resources.appendingPathComponent("jsch-2.28.9.jar"),core,
                  core.deletingLastPathComponent().appendingPathComponent("lib-run/bcprov.jar")]
        guard !jars.contains(where:{$0.path.contains(":")||$0.path.contains("=")}) else{
            throw Problem("不支持当前目录名称。")
        }
        proc.executableURL=resources.appendingPathComponent("runtime/bin/java")
        proc.currentDirectoryURL=profile
        proc.environment=["HOME":profile.path,"CFFIXED_USER_HOME":profile.path,"TMPDIR":tmp.path+"/",
                          "USER":NSUserName(),"LOGNAME":NSUserName(),"LANG":"zh_CN.UTF-8","PATH":"/usr/bin:/bin:/usr/sbin:/sbin"]
        proc.arguments=["-XX:-UsePerfData","-Xmx1536m","-Duser.home="+profile.path,"-Djava.io.tmpdir="+tmp.path,
                        "-Djava.util.prefs.userRoot="+profile.path,"-Duser.language=zh","-Duser.country=CN",
                        "-Dfsagent.client="+core.path,"-Dfsagent.base="+base.path,
                        "-Xdock:name=FinalShell Agent","-javaagent:"+plugin.path,
                        "-cp",jars.map{$0.path}.joined(separator:":"),"AgentEntry"]
        proc.standardInput=FileHandle.nullDevice
        proc.standardOutput=FileHandle.nullDevice
        proc.standardError=FileHandle.nullDevice
        return proc
    }
}
