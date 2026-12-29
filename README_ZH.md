# JVMRTDP 3.0.0

[English](README.md) · [文档目录](docs/README.md) · [MCP 与模型接入](docs/LLM.md)

在终端或 Java 程序里诊断本机 HotSpot JVM。可以浏览类和字节码、查看线程与调试状态，也可以离线分析快照。

| 平台 | 目标 JVM 加载的库 | 验证状态 |
| --- | --- | --- |
| Windows x64 | `jvmrtdp-agent.dll` | 已验证 JDK 21 |
| Linux x64 | `libjvmrtdp-agent.so` | 已验证 WSL2 Ubuntu、JDK 25 |
| macOS arm64 / x64 | `libjvmrtdp-agent.dylib` | 已配置[构建和签名](docs/BUILD.md#macos)，待实机验证 |

## 快速开始

控制端建议使用完整 JDK 21。从源码构建还需 JDK 8、CMake 和 C++17 编译器。Windows 执行 `.\gradlew.bat build`，Linux 或 macOS 执行 `sh gradlew build`。默认打包本机平台，制作多平台 JAR 见[交叉编译指南](docs/BUILD.md#portable)。

```sh
java -jar build/libs/JVMRTDP-3.0.0.jar --tui
java -jar build/libs/JVMRTDP-3.0.0.jar --cli
java -jar build/libs/JVMRTDP-3.0.0.jar tool snapshot_summary --snapshot examples/diagnostics.json
```

进程页按 `/` 过滤，`Enter` 连接，`P` 输入已知 PID。进入目标后，`Ctrl+P` 切换视图，`?` 查快捷键。命令行可以依次输入 `ps`、`attach <pid>`、`stats` 和 `back`。

只连接获准调试的 JVM。暂停线程或写入数据会影响应用，使用前请阅读[连接要求与故障排查](docs/OPERATIONS.md)。

[命令参考](docs/COMMANDS_ZH.md) · [Java API](docs/JAVA-API_ZH.md) · [脚本](docs/SCRIPTING_ZH.md) · [工具与 SDK](docs/TOOLS_ZH.md)
