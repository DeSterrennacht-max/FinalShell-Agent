# FinalShell SSH Agent 进程内扩展

## macOS 1.1.1 · 本机自用的正式版

[安装与使用](release/使用说明.md)。安装包和校验文件在本仓库的 Releases 页。本机构建的产物放在 `build/`，该目录不纳入版本控制。

Apple 芯片 Mac 可通过独立入口加载非官方进程内扩展。在 FinalShell 菜单中按主机、端口和用户名绑定 1Password 的公钥。双击连接后由 1Password 弹窗授权签名，私钥不进入 FinalShell。程序只加载摘要匹配的本机 FinalShell 核心，不修改原版程序文件。可卸载并恢复。包采用本机临时签名，未公证。

本仓库公开供参考。安装包是为作者自己的机器构建的，按原样提供，只适配上面写明的 FinalShell 版本。本项目与 FinalShell、1Password 的开发方没有关联。

**1.1 的变化**　插件版和原版 FinalShell 共用同一份资料目录，首次启动前由管理器确认并完整备份。1Password 没有回应时先提示，90 秒后停止本次连接。1.0.0 使用独立资料目录。

**绑定与连接设置**　已绑定的目标只在连接的认证方法为公钥时用密钥登录。认证方法还是密码的已绑定连接会被拦下并提示去改，保存的密码不发送。1.1.0 曾让这种连接直接用密钥登录，设置页显示与实际不一致，1.1.1 改回。

**构建与自动检查**　`release/package.sh` 和 `release/archive.sh` 构建并打包。`release/tests/transform.sh` 做不启动客户端的静态检查，`release/tests/lifecycle.sh` 检查安装、恢复和资料共用，`release/tests/gui.py` 在沙盒里用临时密钥跑界面场景。命令和所需环境见 [候选版验收记录](docs/mac-rc1.md) 的「本地复测」。

**真实授权测试**　由本人从访达启动程序并操作，配合只监听本机的 `release/tests/loopback_server.py`。不由脚本或自动化工具拉起，因为 1Password 在判断发起请求的应用不在前台时不弹窗。

以下各节和 `docs/` 中的候选版文档是历史记录。

## 早期原型 0.1.0-vm.1 · 仅限离线虚拟机

另有独立的 [Mac 实机回环验证](docs/macos-local.md)。2026-12-18 已在 Mac 的临时副本中通过真实 1Password 和 Touch ID 登录本机测试服务，并验证原生终端和 SFTP 列目录。尚未安装到日常客户端。下文描述原虚拟机版。

在 FinalShell 4.6.5 的原生连接管理器中双击预设公钥连接，插件通过 SSH Agent 协议请求指定 Ed25519 身份签名。原生终端和文件面板共用该连接。已在 ARM64 Linux 虚拟机用临时 OpenSSH Agent 与签名决策模拟器验证。真实 1Password、Touch ID、macOS 客户端和真实服务器均未接入。

## 当前交付

- `src/NativeAgent.java` 在启动时核对实验环境和应用摘要，只为目标会话配置公钥处理器。
- `src/AgentKeys.java` 用目标用户名、回环地址、端口、主机公钥和用户公钥限定请求。只查询身份和请求签名。
- `src/AgentPublicKey.java` 将选中的身份交给内置 SSH 库的公钥认证流程。认证必须得到服务端确认。
- `build/native-vm.jar` 是虚拟机启动扩展，`build/SHA256SUMS` 包含校验值。它需要虚拟机内的测试启动器、JDK 21、ASM 和 JSch。不要放入日常客户端。
- [验收报告](docs/verification.md) 与 [测试画面](build/terminal.png) 记录了实际范围。二进制、截图、镜像和临时日志均只留在本地。

## 隔离与复测

在具备 Apple Silicon、Virtualization.framework、Swift 编译器和 Python 3 的 Mac 上，从项目根目录运行 `sh vm/test.sh`。只复测成功和拒签时可运行 `sh vm/test.sh allow deny`。默认使用本机 `.offline/` 中经摘要校验的内核和基础镜像，每个场景都新建一台内存虚拟机。主机脚本不运行 Java，不启动 FinalShell，不调用 SSH，也不读取现有连接资料。完整测试产物写入该次临时目录的 `build/verified/`。

基础镜像约 280 MiB，未纳入版本控制，不随源码发布。只有明确设置 `INCLUDE_INPUTS` 才重新下载和验证 Alpine 软件包。重建需要 Python cryptography、zstd 和四个与 `vm/image.py` 固定摘要匹配的输入文件。输入目录内分别为 `appinput/finalshell.jar`、`appinput/lib-run/bcprov.jar`、`lib/asm-9.8.jar` 和 `lib/jsch-2.28.9.jar`。镜像生成器只读取指定文件。测试机不设置网卡、共享目录、持久磁盘或宿主机通信套接字，串口只输出。每次启动后在机内生成密钥，关机后密钥随内存释放。

## 使用边界

这是依赖特定构建内部接口的非官方 Java 启动扩展。保持原生主机密钥验证，额外核对预设主机公钥。没有修改厂商程序包。版本或测试环境不符时拒绝加载。当前仅支持虚拟机内指定的合成公钥连接。测试用 SSH 服务只回显固定内容并提供样本文件，忽略系统命令。

日常使用还需要在另一套独立 macOS 测试环境中，使用专用测试账号和测试保险库验证真实授权、拒绝授权、密钥选择和客户端兼容性。不能将当前 JAR 当作可安装的 macOS 插件。
