# 0.1.0-vm.1 虚拟机验收

2026-12-18，Mac 宿主机，Apple Virtualization，ARM64 Alpine Linux 3.22，OpenJDK 21，FinalShell 4.6.5。每个用例独立启动。图形测试在虚拟显示器中实际双击原生连接树，不创建平行 SSH 会话。验证器对照界面、SSH 服务和测试 Agent 的记录。

| 场景 | 结果 | 关键观察 |
| --- | --- | --- |
| 未加载插件 | 通过 | 弹出原生私钥选择器，未请求 Agent |
| 不匹配的用户名 | 通过 | 连接保留原流程，未请求 Agent |
| 插件预设的主机公钥不符 | 通过 | 未枚举 Agent 身份，未登录 |
| Agent 离线 | 通过 | 无签名、无登录 |
| 找不到指定公钥 | 通过 | 枚举一次，没有尝试其他身份 |
| 拒签 | 通过 | 拒绝一次，没有签名成功或建立会话 |
| 服务端拒绝公钥 | 通过 | 没有请求签名，没有建立会话 |
| 允许签名 | 通过 | 一次签名、一次认证，终端输入回显，SFTP 读取目录，文件面板显示 vm-proof.txt |

客户端首先显示原生主机指纹提示，测试程序只接受与当次虚拟机主机指纹一致的目标。主机密钥不符一项额外模拟了插件预设值错误。公钥拒绝、签名拒绝和身份不可用等场景均未观察到密码或本地私钥回退。离线重建启动器后另行复跑了允许和拒签两项。

点击成功会话的关闭按钮后，标签页消失，服务端记录 ConnectionLost。确认连接随关闭而结束，未确认对端收到正常的 SSH 断开消息。早期模拟端未处理窗口尺寸变化，导致登录后断开，修复模拟端后已复测。早期仅注册密钥仓库时仍弹出本地私钥选择器，改为按会话配置内置公钥处理器后通过。

未验证真实 1Password 授权弹窗、Touch ID、长期连接、文件上传下载、不同客户端版本或正式安装。未安装、部署或发布。密钥和连接记录未导出。

## 复核输出

```text
PASS control list 0 sign 0 deny 0 auth 0 input 0 readdir 0
PASS excluded list 0 sign 0 deny 0 auth 0 input 0 readdir 0
PASS host-miss list 0 sign 0 deny 0 auth 0 input 0 readdir 0
PASS offline list 0 sign 0 deny 0 auth 0 input 0 readdir 0
PASS key-miss list 1 sign 0 deny 0 auth 0 input 0 readdir 0
PASS deny list 1 sign 0 deny 1 auth 0 input 0 readdir 0
PASS server-refusal list 1 sign 0 deny 0 auth 0 input 0 readdir 0
PASS allow list 1 sign 1 deny 0 auth 1 input 1 readdir 1
VM plugin SHA256 4a0301411b69300d6f5e227884d6f7eb977ad6b5027e12168078f5d1f1467713
```
