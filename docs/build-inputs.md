# 构建和测试需要的输入文件

[2026-12-19 的完整输入归档](https://github.com/DeSterrennacht-max/FinalShell-Agent/releases/tag/build-inputs-2026-12-19)包含当时 `.offline/` 下的全部 887 个文件，原始文件内容共 724,191,434 字节。输入随独立的 GitHub Release 发布，Git 源码树仍然忽略该目录。需要安装 FinalShell Agent 时请用[正式版安装包](https://github.com/DeSterrennacht-max/FinalShell-Agent/releases/latest)。

## 下载与恢复

在空目录中下载 [ZIP](https://github.com/DeSterrennacht-max/FinalShell-Agent/releases/download/build-inputs-2026-12-19/FinalShell-Agent-build-inputs-2026-12-19.zip) 和[校验文件](https://github.com/DeSterrennacht-max/FinalShell-Agent/releases/download/build-inputs-2026-12-19/FinalShell-Agent-build-inputs-2026-12-19.zip.sha256)，执行以下命令。

```sh
shasum -a 256 -c FinalShell-Agent-build-inputs-2026-12-19.zip.sha256
ditto -x -k FinalShell-Agent-build-inputs-2026-12-19.zip .
cd FinalShell-Agent-build-inputs-2026-12-19
shasum -a 256 -c SHA256SUMS
```

核对 ZIP 和全部 887 个输入文件均显示 OK，再把解压目录中的 `.offline/` 放入全新检出的项目根目录，与 `README.md` 同级。访达中按 ⇧⌘. 可以显示隐藏目录。请勿覆盖已有的开发目录或替换已安装的 FinalShell 文件。归档中的第三方组件沿用各自的许可，来源与说明见下表、归档内的 README.txt 和 notices 目录。

ZIP 的 SHA-256 为 `1a745df8da428e4ab90d556eac6d3c9d4bd3712f19ff670094d95cd56b6781ab`。

## 正式版的构建和自动检查

| 放在哪里 | 是什么 | 版本 | SHA-256 | 从哪里取 |
| --- | --- | --- | --- | --- |
| `.offline/mac/rt/appinput/client.bin` | FinalShell 的核心文件 `finalshell.jar`，改名存放 | FinalShell 4.6.5，macOS Arm | `0454247139b3355d603b5039f19aca5b2300aa8841108e1e2696272d04cbe3b1` | 已安装的 `/Applications/FinalShell.app/Contents/app/finalshell.jar`。虚拟机基础镜像内也含相同的核心样本 |
| `.offline/mac/rt/appinput/lib-run/bcprov.jar` | FinalShell 自带的 Bouncy Castle | 1.73 | `ad3ae628f4459a8fecb5c1a142b5525ce5118817414f97efd92f5448a69180ff` | 同一目录下的 `lib-run/bcprov.jar` |
| `.offline/mac/rt/jdk/` | Eclipse Temurin JDK，目录内是 `Contents/Home/…` | 21.0.13.1+2-LTS，macOS aarch64 | 目录，不单独核对 | Adoptium 发布的 macOS aarch64 JDK 压缩包，解压后改名 |
| `.offline/mac/rt/lib/asm-9.8.jar` | ASM | 9.8 | `876eab6a83daecad5ca67eb9fcabb063c97b5aeb8cf1fca7a989ecde17522051` | Maven Central，`org.ow2.asm:asm:9.8` |
| `.offline/mac/rt/lib/jsch-2.28.9.jar` | JSch | 2.28.9 | `c474d2eaebc8b7d9ff019d9bec37ede5d8d9a102ceae5fcec39b79cee0402c98` | Maven Central，`com.github.mwiede:jsch:2.28.9` |
| `.offline/mac/lib/` | 界面测试用的 Python 包 | asyncssh 2.25.0，cryptography 51.0.1，cffi 2.1.1，pycparser 3.12，typing_extensions 4.16.0 | 目录，不单独核对 | 用 Python 3.12 执行 `pip install --target .offline/mac/lib asyncssh==2.25.0` |

另外需要 macOS arm64、Xcode 命令行工具里的 Swift 编译器、系统自带的沙盒工具，以及 Python 3.12。界面测试里的 `_cffi_backend` 是为 CPython 3.12 编译的，换版本要重新安装上面的 Python 包。

构建和各项检查的命令见[候选版验收记录](mac-rc1.md)的「本地复测」一节。

## FinalShell 更新之后

插件按文件摘要只认 FinalShell 4.6.5 的核心文件。FinalShell 更新后，上表第一行的摘要会变，插件拒绝启动，需要重新适配：`release/java/NativeAgent.java` 和 `release/mac/Lifecycle.swift` 里的摘要、被改写的类和方法名都要按新版本重新核对。本归档可用于复现旧版本的构建环境。

## 只有早期虚拟机原型需要的文件

`vm/` 目录下的原型测试才用得到，正式版的构建和检查都不需要。

| 放在哪里 | 是什么 | SHA-256 |
| --- | --- | --- |
| `.offline/Image` | 测试虚拟机的内核 | `35c54a31037b23d423e56e33b5b9b28e5b786814ccfd3a9c567f0037768dd907` |
| `.offline/base.zst` | 测试虚拟机的基础镜像，约 247 MB | `7a95603bc27f050d6ed2a0de7a7c11f398f692c6ca843be009eb26fc67ad58dc` |

两者由 `vm/image.py` 生成，摘要同时记在 `vm/guest.sha256` 里。
