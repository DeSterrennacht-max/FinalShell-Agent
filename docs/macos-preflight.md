# macOS 虚拟机的 Touch ID 预检

2026-12-18（本机时间）。当前进度为硬件配置校验和检测工具构建。**尚未在客户机内验证 Touch ID，未接入真实 1Password。** 本次没有运行日常 FinalShell 或访问宿主机的 SSH Agent。

## 已执行

- 通过 Apple Virtualization.framework 查询兼容的 macOS 恢复镜像，得到 27.3（26C62）。镜像共 25,967,679,363 字节，仅检查下载响应并抽样读取 24 MiB。没有完整下载、安装或启动客户机系统。
- 用独立标识、空白稀疏磁盘和独立辅助存储构造 macOS 虚拟机。4 个虚拟 CPU，8 GiB 内存，未配置网卡、宿主机目录共享、串口、通信套接字和 USB 控制器。Apple 配置校验通过。虚拟键盘和触控板只用于输入。
- 编译了客户机专用 [GuestBiometry.swift](../vm/macos/GuestBiometry.swift)，检查了二进制签名完整性，未运行。它先检查虚拟 Mac 机型，再用 LocalAuthentication 查询仅限生物识别的策略及传感器类型，无用户认证弹窗。代码将未提供生物识别、未录入、锁定和无法确定分开报告。若机型无法识别则拒绝检查。
- 上次通过验收的 0.1.0-vm.1 仍仅限 Linux 测试。原 JAR 校验值未变。没有修改现有账号、SSH 或客户端配置，也没有连接实际服务器。

## 验收边界

[Apple 的说明](https://support.apple.com/guide/security/magic-keyboard-with-touch-id-secf60513daa/web)指出 Touch ID 传感器需要与 Mac 的安全隔区安全配对。[Parallels 论坛采纳的答复](https://forum.parallels.com/threads/is-touch-id-supported-in-macos-vms.367623/)在 2025 年 6 月称其 macOS 虚拟机当时尚不支持 Touch ID。本机 Virtualization SDK 的公开设备接口未找到可供客户机使用的指纹传感器配置。以上信息无法代替在实际客户机上检查。

按 [1Password 的 SSH 授权说明](https://developer.1password.com/docs/ssh/agent/authorization/)，批准方式取决于设备、系统和应用设置。实际测试须先确认客户机识别 Touch ID，再由本人登录独立测试账号。应在客户机中使用专用公钥和仅监听回环地址的 SSH 测试端，确认签名前出现真实的 1Password 指纹授权请求，拒绝时不登录，批准后由服务端确认登录，并验证原生终端和文件面板。仅解锁应用、批准管理员操作或使用账号密码均不计作指纹签名成功。

如后续确认采用其他认证方式，应单独记录验收范围。不要将宿主机日常 Agent、真实密钥或原有连接导入实验环境。
