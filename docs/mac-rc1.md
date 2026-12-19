# FinalShell Agent 1.0.0-rc.1 隔离验收

2026-12-18 · Apple 芯片 Mac · macOS 27.2.1 · 本机构建，无外部分发

[使用说明](../release/使用说明.md) · [隔离窗口截图](../build/FinalShell-Agent-RC1-editor.png) · [安装包](../build/FinalShell-Agent-1.0.0-rc.1-macOS-arm64.zip) · [SHA-256](../build/FinalShell-Agent-1.0.0-rc.1-macOS-arm64.zip.sha256)

本页记录首次打包和临时 Agent 验收。后续直接使用该安装包的结果见 [RC1 在本机隔离环境中的 1Password 验收](mac-rc1-1password.md)。

## 验收对象

通过独立启动管理器加载的非官方 Java 扩展。只改本次进程中的 SSH 会话处理，原应用入口和文件保留。客户端核心取自隔离的 macOS Arm 4.6.5 样本。未尝试安装到用户目录或启动日常应用。Apple 芯片 macOS 14 为编译目标，未在 14 上验收。

| 内容 | SHA-256 |
| --- | --- |
| ZIP，49,932,711 字节 | `d46bd9497d28fca382c102841237ca75cc065bca04ff071fdd012a1095b11138` |
| FSAgent.jar | `c6afaf62b276f1af23b35364e014e6fba392a65c6466ae06236352f1335c9973` |
| 允许的客户端核心，需另行提供 | `0454247139b3355d603b5039f19aca5b2300aa8841108e1e2696272d04cbe3b1` |
| 允许的 bcprov.jar，需另行提供 | `ad3ae628f4459a8fecb5c1a142b5525ce5118817414f97efd92f5448a69180ff` |

在临时目录解压 ZIP，核对内容清单、路径、CRC、插件 JAR、说明和 `codesign --verify --deep --strict`。包内含最小化 Java 21 运行时、ASM、JSch 及许可说明，不含 FinalShell、真实用户数据、测试驱动或测试密钥。本机临时签名无法证明开发者身份。未执行 Developer ID 签名、[Apple 公证](https://developer.apple.com/documentation/security/notarizing-macos-software-before-distribution)或跨设备 Gatekeeper 测试。

## 安装与卸载

[19 项检查](../release/tests/LifecycleTests.swift)在合成用户目录运行管理器共用的 Swift 代码。测试使用解压后的程序包、一个变更版本号后重新本地签名的升级测试样本，以及一个内容损坏样本。测试沙盒禁止网络和访问用户目录及已安装应用，仅开放测试目录写入。

- 验证安装、更新、拒绝损坏包、更新失败保留旧版、回退、再次切换、卸载、重复卸载、卸载后恢复。
- 验证绑定与模拟原版配置保持不变，拒绝卸载和覆盖同名其他应用，拒绝符号链接，保留有效安装。
- 验证运行排他锁、匹配核心与依赖、拒绝不同核心，以及启动环境使用独立 HOME、CFFIXED_USER_HOME 且未继承 SSH_AUTH_SOCK。
- 未在真实个人目录中通过 Finder 点按安装和卸载。卸载将入口移动到专用恢复目录，保留可恢复程序和个人资料，磁盘占用仍会保留。

## 连接和密钥管理

[测试程序](../release/tests/gui.py)逐场景创建临时用户目录、两把内存密钥和仅监听本机的 SSH/SFTP 测试端。测试使用 ZIP 中的 Java 运行时和插件，在客户端进程内由测试驱动操作真实 Swing 窗口，无系统级键鼠事件。每次先验证沙盒拒绝哨兵文件和无关端口。客户端的对外连接仅允许本次测试端口和临时 Agent 套接字，为实例检查允许本地 UDP 绑定。未使用真实 1Password、日常配置、云同步或远端服务器。

| 测试 | 实测结果 |
| --- | --- |
| 编辑绑定及首次连接 | 从新增菜单打开管理窗口。两把密钥均可选，未预选。刷新、新增、重复保护、更换、解除、重读、权限 0600、冲突写入保护均通过。核对临时主机指纹后持久化，指定密钥完成登录。 |
| 取消首次核对 | 无 Agent 请求，绑定文件没有写入主机指纹。 |
| 指定 Ed25519、指定 RSA | 两个不同的目标分别只使用对应密钥。各成功签名一次，服务端确认认证、终端通道打开，原生 SFTP 面板显示样本文件。 |
| 服务器拒绝公钥 | 仅提交选中的公钥，无签名或其他身份尝试。 |
| Agent 不可用、已绑定密钥缺失 | 均未登录。密钥缺失时只发出列举请求。 |
| 未绑定 | 保留原生选择私钥窗口，无 Agent 请求。 |
| 主机指纹不符、绑定目标错误使用密码模式 | 无 Agent 请求，未登录。 |
| Agent 明确拒签 | 收到一次拒签，没有成功签名、切换身份或打开终端。 |

密钥管理另测了 IPv6、域名规范化、用户名大小写和端口隔离、无效端口、重复记录拒绝。测试通道没有执行真实系统命令。[前期原型](macos-local.md)曾验证真实 1Password 和 Touch ID，不能替代 RC1 的专用账户验收。未验收真实授权提示、长连接、重连、跳板机、云同步、文件传输或其他客户端核心。日常入口、SSH 设置和服务器未改变。

## 本地复测

需要本项目原有的离线样本、Temurin 21.0.13.1、ASM 9.8、JSch 2.28.9 和 AsyncSSH 缓存，另需 macOS arm64、Swift 编译器、Python 3 及系统沙盒。脚本不下载输入，不安装到个人应用程序目录。若测试端口正被占用，先停止测试。

```sh
set -eu
umask 077
unset SSH_AUTH_SOCK JAVA_TOOL_OPTIONS _JAVA_OPTIONS JDK_JAVA_OPTIONS CLASSPATH
export M="$(mktemp -d /private/tmp/fsa.XXXXXXXX)"
export RT="$PWD/.offline/mac/rt"
export JDK="$RT/jdk/Contents/Home" CACHE="$M/cache"
sh release/package.sh
sh release/archive.sh
export CANDIDATE="$(cat "$M/extracted")"
sh release/tests/lifecycle.sh
export BUNDLE_RESOURCES="$CANDIDATE/FinalShell Agent.app/Contents/Resources"
python3 -IBS release/tests/gui.py
```

产物路径见 `$M/drop`。重新构建的程序签名与 ZIP 时间戳可能不同，应对新产物重新验收。测试使用临时目录，脚本不会批量清理文件。
