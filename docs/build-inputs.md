# 构建和测试需要的输入文件

仓库里不含这些文件。它们放在项目根目录的 `.offline/` 下，该目录不纳入版本控制。有的是别人的程序文件，不能随本仓库分发；其余是公开发布的软件，体积较大，按版本重新获取即可。脚本会按下表的 SHA-256 核对。

## 正式版的构建和自动检查

| 放在哪里 | 是什么 | 版本 | SHA-256 | 从哪里取 |
| --- | --- | --- | --- | --- |
| `.offline/mac/rt/appinput/client.bin` | FinalShell 的核心文件 `finalshell.jar`，改名存放 | FinalShell 4.6.5，macOS Arm | `0454247139b3355d603b5039f19aca5b2300aa8841108e1e2696272d04cbe3b1` | 已安装的 `/Applications/FinalShell.app/Contents/app/finalshell.jar`。这是 FinalShell 的程序文件，不要上传或分发 |
| `.offline/mac/rt/appinput/lib-run/bcprov.jar` | FinalShell 自带的 Bouncy Castle | 1.73 | `ad3ae628f4459a8fecb5c1a142b5525ce5118817414f97efd92f5448a69180ff` | 同一目录下的 `lib-run/bcprov.jar` |
| `.offline/mac/rt/jdk/` | Eclipse Temurin JDK，目录内是 `Contents/Home/…` | 21.0.13.1+2-LTS，macOS aarch64 | 目录，不单独核对 | Adoptium 发布的 macOS aarch64 JDK 压缩包，解压后改名 |
| `.offline/mac/rt/lib/asm-9.8.jar` | ASM | 9.8 | `876eab6a83daecad5ca67eb9fcabb063c97b5aeb8cf1fca7a989ecde17522051` | Maven Central，`org.ow2.asm:asm:9.8` |
| `.offline/mac/rt/lib/jsch-2.28.9.jar` | JSch | 2.28.9 | `c474d2eaebc8b7d9ff019d9bec37ede5d8d9a102ceae5fcec39b79cee0402c98` | Maven Central，`com.github.mwiede:jsch:2.28.9` |
| `.offline/mac/lib/` | 界面测试用的 Python 包 | asyncssh 2.25.0，cryptography 51.0.1，cffi 2.1.1，pycparser 3.12，typing_extensions 4.16.0 | 目录，不单独核对 | 用 Python 3.12 执行 `pip install --target .offline/mac/lib asyncssh==2.25.0` |

另外需要 macOS arm64、Xcode 命令行工具里的 Swift 编译器、系统自带的沙盒工具，以及 Python 3.12。界面测试里的 `_cffi_backend` 是为 CPython 3.12 编译的，换版本要重新安装上面的 Python 包。

构建和各项检查的命令见[候选版验收记录](mac-rc1.md)的「本地复测」一节。

## FinalShell 更新之后

插件按文件摘要只认 FinalShell 4.6.5 的核心文件。FinalShell 更新后，上表第一行的摘要会变，插件拒绝启动，需要重新适配：`release/java/NativeAgent.java` 和 `release/mac/Lifecycle.swift` 里的摘要、被改写的类和方法名都要按新版本重新核对。旧版本的核心文件不必保留。

## 只有早期虚拟机原型需要的文件

`vm/` 目录下的原型测试才用得到，正式版的构建和检查都不需要。

| 放在哪里 | 是什么 | SHA-256 |
| --- | --- | --- |
| `.offline/Image` | 测试虚拟机的内核 | `35c54a31037b23d423e56e33b5b9b28e5b786814ccfd3a9c567f0037768dd907` |
| `.offline/base.zst` | 测试虚拟机的基础镜像，约 247 MB | `7a95603bc27f050d6ed2a0de7a7c11f398f692c6ca843be009eb26fc67ad58dc` |

两者由 `vm/image.py` 生成，摘要同时记在 `vm/guest.sha256` 里。
