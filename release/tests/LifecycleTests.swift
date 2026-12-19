import Foundation
import Darwin
@main struct Tests {
    static func require(_ status: Bool, _ label: String) throws {
        guard status else {throw Problem("FAIL \(label)")}
        print("PASS",label)
    }
    static func denied(_ label:String,_ op:()throws->Void)throws {
        do{try op()}catch{print("PASS",label);return}
        throw Problem("Unexpected success: "+label)
    }
    static func main() {
        do{try run()}catch{print("FAIL",error.localizedDescription);exit(1)}
    }
    static func run()throws{
        let args=CommandLine.arguments
        let base=URL(fileURLWithPath:args[1]).resolvingSymlinksInPath()
        guard base.path.hasPrefix("/tmp/fsa.") || base.path.hasPrefix("/private/tmp/fsa.") else{throw Problem("Synthetic home required")}
        let fm=FileManager.default
        func named(_ name:String)->URL {base.appendingPathComponent(name)}
        let sample=named("User")
        if args.count==3 && args[2]=="--check-lock" {
            try denied("running client blocks uninstall"){try Lifecycle(base:sample).uninstall()}
            return
        }
        try fm.createDirectory(at:sample,withIntermediateDirectories:false)
        let lifecycle=Lifecycle(base:sample)
        let fresh=URL(fileURLWithPath:args[2]).resolvingSymlinksInPath()
        let old=URL(fileURLWithPath:args[3]).resolvingSymlinksInPath()
        let invalid=URL(fileURLWithPath:args[4]).resolvingSymlinksInPath()
        let realMarker=sample.appendingPathComponent("Library/FinalShell/config.json")
        try fm.createDirectory(at:realMarker.deletingLastPathComponent(),withIntermediateDirectories:true)
        try Data("untouched".utf8).write(to:realMarker)
        try lifecycle.install(from:old)
        let marker=lifecycle.state.appendingPathComponent("bindings.v1")
        try Data("binding".utf8).write(to:marker)
        try require(try lifecycle.checkedVersion(lifecycle.target)=="0.9.9","install")
        // A folder left behind by an earlier install must be cleared as well.
        let stale=lifecycle.state.appendingPathComponent(".prepare-stale")
        try fm.createDirectory(at:stale,withIntermediateDirectories:false)
        try lifecycle.install(from:fresh)
        let info=NSDictionary(contentsOf:fresh.appendingPathComponent("Contents/Info.plist"))
        let build=info?["CFBundleVersion"] as? String ?? ""
        let now=info?["CFBundleShortVersionString"] as? String ?? ""
        try require(!now.isEmpty && now != "0.9.9" && (try lifecycle.checkedVersion(lifecycle.target))==now,"upgrade")
        try require(!build.isEmpty && lifecycle.label(lifecycle.target)=="\(now)（构建 \(build)）" &&
                    lifecycle.label(old)=="0.9.9（构建 \(build)）" && lifecycle.label(named("missing"))=="未知版本",
                    "version label shows the build number")
        try denied("modified package blocked"){try lifecycle.install(from:invalid)}
        try require(try lifecycle.checkedVersion(lifecycle.target)==now,"failed update preserves active build")
        try require(try fm.contentsOfDirectory(atPath:lifecycle.state.path).filter{$0.hasPrefix(".prepare-")}.isEmpty,"no staging folder left behind")
        try lifecycle.restore()
        try require(try lifecycle.checkedVersion(lifecycle.target)=="0.9.9","restore previous version")
        try lifecycle.restore()
        try require(try lifecycle.checkedVersion(lifecycle.target)==now,"reverse restore")
        try lifecycle.uninstall()
        try require(!lifecycle.installed,"uninstall")
        try lifecycle.uninstall()
        try require(!lifecycle.installed,"uninstall repeated")
        try lifecycle.restore()
        try require(try lifecycle.checkedVersion(lifecycle.target)==now,"restore after uninstall")
        try require(try Data(contentsOf:marker)==Data("binding".utf8),"mapping intact")
        try require(try Data(contentsOf:realMarker)==Data("untouched".utf8),"original profile unchanged")
        // One list for both clients: the plugin client reads and writes the original client's data.
        func text(_ url:URL)->String? {(try? Data(contentsOf:url)).flatMap{String(data:$0,encoding:.utf8)}}
        func copies()throws->[String] {try fm.contentsOfDirectory(atPath:lifecycle.state.path).filter{$0.hasPrefix("DataBackup-")}}
        let data=lifecycle.original, entry=lifecycle.linked
        try fm.createDirectory(at:entry.appendingPathComponent("conn"),withIntermediateDirectories:true)
        try Data("own".utf8).write(to:entry.appendingPathComponent("conn/mine.json"))
        try fm.createDirectory(at:data.appendingPathComponent("update"),withIntermediateDirectories:false)
        try Data("installer".utf8).write(to:data.appendingPathComponent("update/package.pkg"))
        try fm.createDirectory(at:data.appendingPathComponent("conn"),withIntermediateDirectories:false)
        try Data("server".utf8).write(to:data.appendingPathComponent("conn/one.json"))
        try require(try !lifecycle.shared(),"separate data before sharing")
        let copy=try lifecycle.share()
        try require(try lifecycle.shared() && (try fm.destinationOfSymbolicLink(atPath:entry.path))==data.path,"plugin client uses the original data")
        try require(text(realMarker)=="untouched" && text(data.appendingPathComponent("conn/one.json"))=="server","sharing leaves the original data as it was")
        try require(copy != nil && text(copy!.appendingPathComponent("config.json"))=="untouched" &&
                    text(copy!.appendingPathComponent("conn/one.json"))=="server" &&
                    !lifecycle.exists(copy!.appendingPathComponent("update")),"original data copied aside before sharing")
        let aside=try fm.contentsOfDirectory(atPath:entry.deletingLastPathComponent().path).filter{$0.hasPrefix("FinalShell.standalone-")}
        try require(aside.count==1 && text(entry.deletingLastPathComponent().appendingPathComponent(aside[0]+"/conn/mine.json"))=="own","earlier separate list kept")
        try Data("written by plugin client".utf8).write(to:entry.appendingPathComponent("probe"))
        try require(text(data.appendingPathComponent("probe"))=="written by plugin client","changes land in the original data")
        try require(try lifecycle.share()==nil && (try copies()).count==1,"sharing twice changes nothing")
        let odd=Lifecycle(base:named("Odd"))
        try fm.createDirectory(at:odd.linked.deletingLastPathComponent(),withIntermediateDirectories:true)
        try fm.createSymbolicLink(at:odd.linked,withDestinationURL:named("elsewhere"))
        try denied("foreign data entry blocked"){try odd.share()}
        let turned=Lifecycle(base:named("Turned"))
        try fm.createDirectory(at:turned.original.deletingLastPathComponent(),withIntermediateDirectories:true)
        try fm.createDirectory(at:named("elsewhere"),withIntermediateDirectories:false)
        try fm.createSymbolicLink(at:turned.original,withDestinationURL:named("elsewhere"))
        try denied("redirected original data blocked"){try turned.share()}
        try require(try fm.contentsOfDirectory(atPath:named("elsewhere").path).isEmpty && !turned.exists(turned.linked),"blocked sharing writes nothing")
        let stranger=Lifecycle(base:named("Other"))
        try fm.createDirectory(at:stranger.target,withIntermediateDirectories:true)
        try denied("foreign app uninstall blocked"){try stranger.uninstall()}
        try denied("foreign app overwrite blocked"){try stranger.install(from:fresh)}
        let link=Lifecycle(base:named("Link"))
        try fm.createDirectory(at:link.apps,withIntermediateDirectories:true)
        try fm.createSymbolicLink(at:link.target,withDestinationURL:lifecycle.target)
        try denied("symlink uninstall blocked"){try link.uninstall()}
        try require(try lifecycle.checkedVersion(lifecycle.target)==now,"original install intact")
        let running=lifecycle.state.appendingPathComponent("running.lock")
        let f=Darwin.open(running.path,O_RDWR)
        guard f>=0,lockf(f,F_TLOCK,0)==0 else{throw Problem("lock failed")}
        let child=Process()
        child.executableURL=URL(fileURLWithPath:args[0])
        child.arguments=[base.path,"--check-lock"]
        try child.run()
        child.waitUntilExit()
        Darwin.close(f)
        try require(child.terminationStatus==0 && lifecycle.installed,"exclusive application lock")
        let core=try lifecycle.checkedClient(at:named("input"))
        try require(core.path==named("input/finalshell.jar").path,"supported core and dependency")
        let p=try lifecycle.client(resources:fresh.appendingPathComponent("Contents/Resources"),core:core)
        try Data("incompatible".utf8).write(to:core)
        try denied("incompatible client blocked"){_=try lifecycle.checkedClient(at:named("input"))}
        try require(p.environment?["HOME"]==lifecycle.profile.path && p.environment?["CFFIXED_USER_HOME"]==lifecycle.profile.path && p.environment?["SSH_AUTH_SOCK"]==nil,"launch configuration isolation")
    }
}
