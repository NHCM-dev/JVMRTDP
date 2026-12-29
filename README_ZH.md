# JVMRTDP 3.0.0

[English](README.md) · [文档目录](docs/README.md) · [Java API](docs/JAVA-API_ZH.md) · [MCP 与模型接入](docs/LLM.md)

**面向本机 HotSpot JVM 的运行时检查、调试与诊断工具。**

JVMRTDP 可以通过交互式终端或 Java 程序查看运行中的 Java 应用，集成类与字节码浏览、运行时统计、调试器视图和离线诊断。控制端使用 JDK Attach API，并通过原生 JNI/JVMTI 桥提供运行时服务。

## 主要用途

- **应用诊断**：查看堆内存、线程数量、已加载类数量和运行时间。
- **运行时类浏览**：浏览包、类、字段、方法及 JVM 描述符。
- **字节码分析**：检查 class 文件、字节码及反编译后的 Java 代码。
- **交互式调试**：在终端查看调用栈、局部变量及调试状态。
- **离线分析**：无需连接运行中的 JVM，即可分析已有快照或 class 文件。
- **程序化集成**：通过 Java 库、脚本、结构化 CLI、Python/Node.js SDK 和 MCP 使用诊断功能。

独立 MCP 服务仅处理明确指定的离线数据，不连接目标进程或执行目标命令。

## 平台支持

| 目标 JVM 平台 | 原生库 | 验证状态 |
| --- | --- | --- |
| Windows x64 | `jvmrtdp-agent.dll` | 已验证 JDK 21 |
| Linux x64 | `libjvmrtdp-agent.so` | 已验证 WSL2 Ubuntu、JDK 25 |
| macOS arm64 / x64 | `libjvmrtdp-agent.dylib` | 已配置构建与签名，待运行验证 |

上述为已记录的测试配置，并不代表所有 JDK 版本及发行版均已验证。控制端建议使用完整 JDK 21。Windows 与 WSL 属于不同的进程环境。

## 从源码构建

### 环境要求

- Git
- 完整 JDK 21：运行 Gradle 及控制端
- 完整 JDK 8：编译 Java 源码，提供 `tools.jar`、JNI 与 JVMTI 头文件
- CMake 3.20+ 和 C++17 编译器
- Windows：Visual Studio C++ 桌面开发工具及 Windows SDK
- Linux：GCC 或 Clang，以及 Make 或 Ninja
- macOS：Xcode 命令行工具和 `codesign`

项目自带 Gradle Wrapper，无需另外安装 Gradle。

```sh
git clone https://github.com/NHCM-dev/JVMRTDP.git
cd JVMRTDP
```

将 `JAVA_HOME` 指向 JDK 21，并确保 Gradle 能发现 JDK 8。

**Linux / macOS**

```sh
sh gradlew -q javaToolchains
sh gradlew build
```

**Windows（PowerShell）**

```powershell
.\gradlew.bat -q javaToolchains
.\gradlew.bat build
```

Gradle 会编译 Java 源码，并调用 CMake 构建、安装和打包本机原生库。

| 构建产物 | 用途 |
| --- | --- |
| `build/libs/JVMRTDP-3.0.0.jar` | 独立可执行 JAR |
| `build/libs/jvmrtdp-3.0.0-library.jar` | Java 库，需要额外依赖 |
| `build/native-install/natives/` | 本机构建的原生库 |

默认仅打包本机平台。制作多平台 JAR 请参阅 [Zig 交叉编译](docs/BUILD.md#portable) 和 [macOS 构建与签名](docs/BUILD.md#macos)。Java 代码及原生库应保持版本一致。

## 快速开始

构建完成后，在仓库根目录运行：

```sh
java -jar build/libs/JVMRTDP-3.0.0.jar --version
java -jar build/libs/JVMRTDP-3.0.0.jar --help
java -jar build/libs/JVMRTDP-3.0.0.jar --tui
```

使用 `--cli` 进入交互式命令行。不带参数启动时，通常在交互式终端打开 TUI。

### 教程一：离线分析快照

此示例无需运行目标 Java 程序、连接 JVM 或使用 AI 模型。仓库提供了合成快照 [examples/diagnostics.json](examples/diagnostics.json)。

```sh
java -jar build/libs/JVMRTDP-3.0.0.jar tools --snapshot examples/diagnostics.json
java -jar build/libs/JVMRTDP-3.0.0.jar tool snapshot_summary --snapshot examples/diagnostics.json
java -jar build/libs/JVMRTDP-3.0.0.jar tool threads --snapshot examples/diagnostics.json filter=worker limit=5
java -jar build/libs/JVMRTDP-3.0.0.jar tool frames --snapshot examples/diagnostics.json stop=0
```

示例包含两个线程，以及位于 `demo.Queue.poll()I` 源码第 24 行（BCI 2）的调试停止点。工具以 JSON 返回结果，可供其他程序处理。参数、过滤和分页见[诊断工具指南](docs/TOOLS_ZH.md)。

### 教程二：诊断自己的 Java 测试程序

在单独的测试目录中新建 `Demo.java`：

```java
public class Demo {
    public static void main(String[] args) throws InterruptedException {
        System.out.println("Demo PID: " + ProcessHandle.current().pid());
        Thread.sleep(600_000L);
    }
}
```

使用 JDK 21，在一个终端执行 `java Demo.java`。然后打开另一个终端，在 JVMRTDP 仓库根目录运行：

```sh
java -jar build/libs/JVMRTDP-3.0.0.jar --cli
```

在交互式命令行依次输入：

```text
ps
attach <pid>
stats
tool runtime_stats
back
exit
```

将 `<pid>` 替换为 Demo 输出的 PID。`stats` 显示可读的运行时统计，`tool runtime_stats` 返回 JSON。`back` 断开连接并返回控制端，`exit` 退出。最后在原终端停止 Demo 程序。

控制端和目标程序应运行在同一授权系统账户、同一操作系统与 PID 命名空间中。连接被拒绝时，请参阅[连接要求](docs/OPERATIONS.md)，或使用离线教程。

### 教程三：使用 TUI

使用 `--tui` 启动，选择自己的测试 JVM。以下快捷键可用于浏览：

| 快捷键 | 功能 |
| --- | --- |
| Up / Down | 移动选择 |
| Enter | 打开所选项目 |
| / | 过滤当前列表 |
| P（进程页） | 输入已知 PID |
| R（进程页） | 刷新进程列表 |
| Ctrl+P | 查找目标视图 |
| Tab / Shift+Tab | 切换视图 |
| Backspace | 返回上一级 |
| ? | 查找快捷键 |
| F2 | 切换至 CLI |
| Q | 返回或退出 |

CLI 和 TUI 共享目标会话。完整命令及快捷键见[命令参考](docs/COMMANDS_ZH.md)。

## 作为 Java 库使用

发布到本地 Maven 仓库：

```sh
sh gradlew publishToMavenLocal
```

Windows 使用 `.\gradlew.bat publishToMavenLocal`。

Gradle（Kotlin DSL）：

```kotlin
repositories {
    mavenLocal()
}
dependencies {
    implementation("nhcm.jvmrtdp:jvmrtdp:3.0.0")
}
```

通过公开 API 枚举可发现的 JVM（不连接目标）：

```java
import nhcm.jvmrtdp.api.JvmProcessInfo;
import nhcm.jvmrtdp.api.JvmRtdpClient;

public class Example {
    public static void main(String[] args) {
        try (JvmRtdpClient client = JvmRtdpClient.open()) {
            for (JvmProcessInfo process : client.processes()) {
                System.out.printf("%d  %s%n",
                        process.pid(), process.displayName());
            }
        }
    }
}
```

进一步使用请参阅 [Java 库指南](docs/LIBRARY_ZH.md)、[Java API](docs/JAVA-API_ZH.md) 和[示例源码](examples/library/LibraryExample.java)。

## 项目结构

| 路径 | 内容 |
| --- | --- |
| `src/main/java/` | 控制端、公开 API、Agent、协议和终端界面 |
| `CPPProjects/JVMRTDP/` | 原生 JNI/JVMTI 桥 |
| `decompilers/` | 随源码构建的反编译器 |
| `sdk/` | Python 与 Node.js 诊断 SDK |
| `examples/` | 示例数据与 Java 库示例 |
| `docs/` | 详细指南与 API 文档 |
| `src/test/`、`tests/` | 单元测试和集成测试 |
| `build.gradle`、`CMakeLists.txt` | Java 打包及原生库构建配置 |

## 常见问题

| 问题 | 排查方式 |
| --- | --- |
| Gradle 找不到 JDK 8 | 执行 `javaToolchains` 检查已安装的 JDK 路径。 |
| 进程列表为空 | 检查完整 JDK、系统账户、进程环境，并刷新列表。 |
| 连接被拒绝 | 检查目标 JVM 的授权连接策略，不绕过限制。 |
| 缺少原生库资源 | 检查 JAR 内是否包含目标系统及架构对应的资源。 |
| 原生库加载失败 | 检查架构、依赖库及宿主签名策略。 |
| TUI 显示异常 | 使用 UTF-8 真实终端，或切换至 CLI。 |

详细说明见[构建指南](docs/BUILD.md)和[连接与排障](docs/OPERATIONS.md)。

## 文档导航

| 内容 | 文档 |
| --- | --- |
| 构建、交叉编译、打包与签名 | [Build](docs/BUILD.md) |
| 连接、使用与排障 | [Operations](docs/OPERATIONS.md) |
| CLI、TUI 和调试器 | [命令参考](docs/COMMANDS_ZH.md) |
| Java 库与 API | [库指南](docs/LIBRARY_ZH.md) · [API 参考](docs/JAVA-API_ZH.md) |
| 批处理及 .jrd 脚本 | [脚本指南](docs/SCRIPTING_ZH.md) |
| 离线诊断及 SDK | [工具指南](docs/TOOLS_ZH.md) |
| MCP 及模型接入 | [LLM 指南](docs/LLM.md) |
| 内部架构与 JVMTI | [架构](docs/ARCHITECTURE.md) · [JVMTI 覆盖范围](docs/JVMTI-API-COVERAGE_ZH.md) |
| 测试及性能 | [测试](docs/TESTING.md) · [性能](docs/PERFORMANCE.md) |

## 使用注意事项

仅检查自己拥有或明确获准调试的 JVM。实时会话会加载 Agent，部分调试或插桩操作可能暂停线程或修改应用状态。建议先使用可随时重启的测试 JVM。断开会话后，Agent 代码仍可能保留至目标退出。共享诊断数据前应检查并脱敏，并遵守目标 JVM 与操作系统的安全策略。

## 许可证

JVMRTDP 使用 [MIT License](LICENSE)。[decompilers/](decompilers/) 中的第三方组件保留各自的许可证。
