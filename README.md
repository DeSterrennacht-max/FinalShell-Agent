# FinalShell Agent

让 FinalShell 用 1Password 里的 SSH 密钥和 Touch ID 登录服务器。私钥始终留在 1Password 里，不进入 FinalShell。

这是非官方扩展，与 FinalShell、1Password 的开发方没有关联。安装包是为作者自己的机器构建的，按原样提供。

当前版本 **1.2.0**　·　[下载安装包](https://github.com/DeSterrennacht-max/FinalShell-Agent/releases/latest)　·　[完整使用说明](release/使用说明.md)

## 需要什么

- Apple 芯片的 Mac，macOS 14 或更新。
- 装在「应用程序」里的 FinalShell 4.6.5。其他版本会被拒绝启动，原版不受影响。
- 1Password 桌面版，并已开启 SSH Agent。它没在运行时，插件会在需要时自动打开它。
- 服务器已经授权你在 1Password 里的那把公钥。

## 安装

1. 打开 [Releases 页](https://github.com/DeSterrennacht-max/FinalShell-Agent/releases/latest)，下载 `FinalShell-Agent-版本号-macOS-arm64.zip`，双击解压。
2. 退出正在运行的 FinalShell。
3. 打开解压出的 **FinalShell Agent**，点 **安装到我的应用程序**。已经装过旧版时，这个按钮叫 **安装此版本**。
4. 看到「已安装 FinalShell Agent」就装好了。程序在个人应用程序目录 `~/Applications`，在启动台或聚焦搜索里搜 FinalShell Agent 就能找到。
5. 解压出来的文件夹可以删掉，否则搜索时会出现两个同名程序。ZIP 留着，以后恢复时用。

安装包没有经过 Apple 公证，从网上下载后 macOS 可能会拦下。只在你核对过校验值、并且信任这份构建时，才到「系统设置 → 隐私与安全性」里选择仍要打开。也可以按下文从源码自己构建。

## 开始使用

1. 打开 **FinalShell Agent**，点 **启动 FinalShell**。以后都从这里进入。
2. 第一次启动会问是否与原版 FinalShell 共用资料。点 **备份并共用**，它会先把原版资料完整备份，再让两边使用同一份服务器列表。
3. 没有绑定的服务器和原来一样，用保存的密码或私钥登录。

### 让一台服务器改用指纹登录

1. 编辑这台服务器的连接，把认证方法改成 **公钥**，私钥留空，保存。
2. 按 **⇧⌘K**，点 **新增绑定**，填入同样的主机、端口和用户名，选择 1Password 里的密钥，保存。
3. 双击连接，在 1Password 弹出的窗口里按指纹。

更换密钥、解除绑定和各种提示的处理见[完整使用说明](release/使用说明.md)。

## 卸载

1. 退出插件版的 FinalShell。
2. 打开 **FinalShell Agent**，点 **卸载并恢复原版**，再确认。
3. 之后直接打开原版 FinalShell 使用。服务器资料一直在原版自己的目录里，不受影响。

卸载只移走程序入口，会保留密钥绑定、资料备份和一份可恢复的程序。想彻底清除，再把 `~/Library/Application Support/FinalShellAgent` 这个文件夹移到废纸篓。里面有首次共用前的资料备份，确认不需要再删。删除它不会动到原版 FinalShell 的资料。

认证方法改成公钥的连接，在原版 FinalShell 里要改回密码才能用密码登录。

卸载后想重新启用：打开安装包里的 **FinalShell Agent**，点 **恢复已卸载版本**。

## 它怎么工作，改了什么

- 通过独立入口启动 FinalShell，并在启动时加载扩展。原版 FinalShell 的程序文件不改动，直接打开原版时一切照旧。
- 只加载文件摘要匹配的 FinalShell 4.6.5 核心，对不上就拒绝启动。
- 按「主机 + 端口 + 用户名」绑定密钥。已绑定的服务器只用这把密钥登录，不会退回密码。绑定同时记住服务器的主机指纹，对不上就拦下。
- 插件版和原版共用同一份资料目录 `~/Library/FinalShell`，两者不能同时运行。
- 连接已绑定的服务器时，如果 1Password 没在运行，会在后台打开它并等它就绪，最多等 20 秒。
- 1Password 没有回应时，15 秒后提示去哪里找授权请求，90 秒后停止本次连接。

## 已知限制

- 只适配 Apple 芯片 Mac 上的 FinalShell 4.6.5。FinalShell 更新后需要重新适配。
- 1Password 判断发起请求的应用不在前台时不弹指纹窗口。请从访达或启动台打开程序，并在它的窗口里操作。
- 传文件时 FinalShell 会另开一条连接。1Password 设为每次批准时，会多按一次指纹。
- 服务器在公钥之外还要求第二步验证时无法登录。
- 安装包采用本机临时签名，未公证。

## 从源码构建和测试

`release/package.sh` 和 `release/archive.sh` 构建并打包。`release/tests/transform.sh` 做不启动客户端的静态检查，`release/tests/lifecycle.sh` 检查安装、恢复和资料共用，`release/tests/gui.py` 在沙盒里用临时密钥跑界面场景。命令和所需环境见[候选版验收记录](docs/mac-rc1.md)的「本地复测」。可下载[完整构建输入归档](https://github.com/DeSterrennacht-max/FinalShell-Agent/releases/tag/build-inputs-2026-12-19)，也可按[构建输入清单](docs/build-inputs.md)自行准备。本机构建的产物放在 `build/`，该目录不纳入版本控制。

接入真实 1Password 的测试由人从访达启动程序并操作，配合只监听本机的 `release/tests/loopback_server.py`。不由脚本拉起，因为 1Password 在判断发起请求的应用不在前台时不弹窗。

## 版本记录

- **1.2.0**　1Password 没在运行时自动打开它，再继续连接。
- **1.1.2**　使用说明重新编排，安装完成时提示可以删掉解压出来的文件夹。登录行为与 1.1.1 相同。
- **1.1.1**　已绑定的服务器要把连接的认证方法设为公钥，仍是密码的连接会被拦下并提示。
- **1.1.0**　与原版 FinalShell 共用同一份资料。1Password 没有回应时提示并超时。
- **1.0.0**　第一个正式版，使用独立的资料目录。

候选版和早期原型的记录在 [`docs/`](docs/) 里，其中[虚拟机原型的说明](docs/prototype-0.1.0-vm.md)原先写在本页。

## 历史开发分支

[archive/rc2-wip](https://github.com/DeSterrennacht-max/FinalShell-Agent/tree/archive/rc2-wip) 保留 RC2 的交接快照。[archive/rc2-fixes](https://github.com/DeSterrennacht-max/FinalShell-Agent/tree/archive/rc2-fixes) 保留后续的会话绑定修复和回环测试工具。两条分支仅供追溯，日常安装请下载[最新正式版](https://github.com/DeSterrennacht-max/FinalShell-Agent/releases/latest)。
