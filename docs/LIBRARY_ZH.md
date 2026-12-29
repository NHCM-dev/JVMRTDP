# JVMRTDP Java 库指南

[文档目录](README.md) · [连接与排障](OPERATIONS.md) · [模型指南](LLM.md)

[English](LIBRARY.md) | [中文](LIBRARY_ZH.md)

JVMRTDP 可通过 `nhcm.jvmrtdp.api` 中的公开 API 嵌入其他 Java 应用。构建仍会同时生成供 CLI 和 TUI 使用的独立可执行 JAR。

包含事件回调、断点、字段 Watch、调试器和插桩完整示例的任务式说明见 [Java API 参考](JAVA-API_ZH.md)。

## 1. 安装

将开发构建发布到本地 Maven 仓库：

```powershell
.\gradlew.bat publishToMavenLocal
```

Gradle：

```kotlin
repositories {
    mavenLocal()
}

dependencies {
    implementation("nhcm.jvmrtdp:jvmrtdp:3.0.0")
}
```

Maven：

```xml
<dependency>
  <groupId>nhcm.jvmrtdp</groupId>
  <artifactId>jvmrtdp</artifactId>
  <version>3.0.0</version>
</dependency>
```

本地文件依赖使用 `build/libs/jvmrtdp-3.0.0-library.jar`。库产物包含 JVMRTDP 类、[构建时选择的平台库](BUILD.md#portable)和反编译器实现。Maven/Gradle 元数据会提供 ASM、Gson 2.14.0 与 JLine；使用文件依赖时，字节码 API 需自行添加 `asm-tree` 与 `asm-util`，终端控制类需添加 JLine。`build/libs/JVMRTDP-3.0.0.jar` 仍是自包含可执行程序。

发布产物包括库 JAR、源码包、Javadoc 和 Maven POM。自动模块名为 `nhcm.jvmrtdp`。

可编译示例位于 [`examples/library/LibraryExample.java`](../examples/library/LibraryExample.java)。

[工具与接入指南](TOOLS_ZH.md) · `JvmTools` / `JvmRtdpSession.tools()` / `McpServer` / `DiagnosticChat`

## 2. 发现进程

进程列表来自 JDK Attach，窗口标题为空，架构显示为 `unknown`。目标 JVM 启动代理时自行选择动态库。Linux 和 macOS 可使用 `sh gradlew publishToMavenLocal` 发布本地构建。

```java
import nhcm.jvmrtdp.api.JvmProcessInfo;
import nhcm.jvmrtdp.api.JvmRtdpClient;

try (JvmRtdpClient client = JvmRtdpClient.open()) {
    for (JvmProcessInfo process : client.processes()) {
        System.out.printf("%d  %s  %s%n",
                process.pid(), process.uptime(), process.displayName());
    }
}
```

`JvmProcessInfo` 是不可变快照。再次调用 `client.process(pid)` 或 `client.processes()` 可刷新进程状态。

## 3. 连接与关闭

```java
import nhcm.jvmrtdp.api.JvmRtdpClient;
import nhcm.jvmrtdp.api.JvmRtdpSession;

try (JvmRtdpClient client = JvmRtdpClient.open();
     JvmRtdpSession session = client.attach(pid)) {
    System.out.println(session.targetDisplayName());
    System.out.println(session.agentVersion());
    System.out.println(session.nativeAvailable());
}
```

`JvmRtdpClient` 拥有其创建的会话。关闭会话会释放调试器状态、上下文对象、工作区句柄、协议连接和客户端注册；关闭客户端会关闭仍处于打开状态的全部会话。

## 4. 连接选项

```java
import nhcm.jvmrtdp.api.AttachOptions;

AttachOptions options = AttachOptions.builder()
        .agentJar(java.nio.file.Paths.get("<path-to-JVMRTDP.jar>"))
        .timeout(java.time.Duration.ofSeconds(30))
        .build();

try (JvmRtdpSession session = client.attach(pid, options)) {
    // 使用目标 JVM。
}
```

通过 JAR 依赖加载 JVMRTDP 时，默认选项会自动定位该 JAR。从 IDE 或展开的 classes 目录运行时，需要显式指定 `agentJar`。

## 5. 执行上下文命令

`execute` 可在不要求宿主程序模拟终端输入的情况下使用 CLI 的上下文命令：

```java
import nhcm.jvmrtdp.api.JvmRtdpCommandResult;

JvmRtdpCommandResult result = session.execute(
        "decompile method com.example.Service run ()V --engine cfr");

if (result.successful()) {
    System.out.print(result.standardOutput());
} else {
    System.err.println(result.failureType() + ": " + result.failureMessage());
}
```

`standardOutput` 和 `standardError` 分开保存。命令写入错误诊断或抛出异常时，结果会标记为失败。`requireSuccess()` 成功时返回当前结果，失败时抛出包含该结果的 `JvmRtdpCommandException`。

CLI 控制命令（例如 `back` 或 `exit`）被请求时，`sessionContinuationRequested()` 为 false，但不会自动关闭库会话。

## 6. 类型化 API

不希望解析文本输出时，使用类型化 API：

```java
import nhcm.jvmrtdp.controllerside.analysis.DecompilerEngine;
import nhcm.jvmrtdp.handles.java.RemoteClass;

RemoteClass service = session.findClass("com.example.Service");
String source = service.decompile(DecompilerEngine.CFR).source();
byte[] classBytes = service.getClassBytes();

System.out.println(session.jvmti().phase());
System.out.println(session.jvmti().capabilityStatuses());
```

主要入口：

| API | 用途 |
| --- | --- |
| `session.findClass()` | 解析已加载类 |
| `session.classPathCatalog()` / `refreshClassPathCatalog()` | 独立浏览 classpath 中尚未加载的 class 文件 |
| `session.forceLoadClass()` | 在目标端执行 `Class.forName` |
| `session.jni()` | 类、对象、字段、方法、数组、搜索和物化 |
| `session.jvmti()` | capability、线程、栈、local、事件、断点、tag 和类操作 |
| `session.operations()` | 基于工作区的构造、调用、读取和写入 |
| `session.context()` | 嵌入式 CLI 命令使用的上下文栈 |
| `session.workspace()` | 具名类和对象句柄 |
| `session.debugger()` | 可逆分析冻结和调试器协调 |
| `session.references()` | 强/弱对象快照与实时实例/静态字段槽 |
| `session.stringHooks()` | String 分配条件、字段监视与方法进入/退出 Hook |
| `session.serverHandle()` | 高级认证协议访问 |

远程对象句柄是强引用。不再使用 `RemoteObject`、`RemoteJvmtiThread`、部署、回调和其他可关闭句柄时，应尽快关闭。

### 托管对象与字段引用

`JvmReferenceManager` 独立持有目标端句柄。强引用会保持对象存活；弱引用不占用 JVMTI tag，也不会阻止 GC：

```java
RemoteClass config = session.findClass("com.example.Config");
RemoteField singleton = config.getStaticField("INSTANCE");
session.references().trackStaticField("service", singleton);

try (RemoteObject service = session.references().acquire("service")) {
    session.references().trackObject(
            "service-weak", service, JvmReferenceStrength.WEAK);
}

for (JvmReferenceInfo info : session.references().refreshAll()) {
    System.out.println(info.name() + " " + info.state());
}
session.references().setNull("service");
session.references().release("service-weak");
```

状态包括 `LIVE`、`NULL`、`COLLECTED`、`RELEASED` 和 `ERROR`。`trackField` 与 `trackStaticField` 在刷新时重新读取字段；`replace`/`setNull` 写回字段；`acquire` 返回由调用者关闭的新强句柄。

### String Hook

```java
RemoteField message = config.getStaticField("message");
session.stringHooks().watchField("message-write", message, true, null);
session.stringHooks().breakMethod("parse-exit", JvmStringHookKind.METHOD_EXIT,
        "com.example.Parser", "parse",
        "(Ljava/lang/String;)Ljava/lang/String;");
session.stringHooks().breakAllocation("secret-created",
        JvmStringAllocationSpec.builder()
                .contentGlob("*secret-token*")
                .createdFrom("com.example.*", "*", "*")
                .caseSensitive(false)
                .mode(JvmStringAllocationMode.FAST)
                .includeLdc(true)
                .oneShot()
                .build());

try (RemoteObject value = session.stringHooks().acquireValue("message-write")) {
    System.out.println(value.displayValue());
}
session.stringHooks().trackValue("message-write", session.references(),
        "message", JvmReferenceStrength.STRONG);
```

字段 Hook 使用 JVMTI 字段访问/修改监视点，可选择所有实例或精确接收者。方法 Hook 使用托管 `METHOD_ENTRY`/`METHOD_EXIT` 事件断点。内置 CLI/TUI 会自动把 Hook 命中与共享调试器关联；自定义界面可将 `debuggerStates()` 传给 `observe(...)`。String 不可变，`replaceValue` 替换字段引用，而不是改写 String 内部数组。

Allocation Hook 默认使用低开销 `FAST`，临时在 `String.<init>` 构造器返回处加入轻量探针，
并在进入 native/JVMTI 前先做内容预过滤；需要覆盖 VM/native 或已被 JIT intrinsic 化的 String 时才选 `COMPLETE`，它会开启
高频全局分配事件。`oneShot`、`maximumHits`、`sampleEvery` 可限制停止频率，并在没有 armed Hook
时关闭热路径。`includeLdc(true)` 可选择观察匹配 String 常量的 `ldc`/`ldc_w` 使用；已加载
方法直接设置精确 JVMTI 断点而不重转换，后续加载类使用过滤探针，并以 `returnState=ldc`
暂停在实际方法/BCI。由于同一个 intern 字面量可能反复执行，该选项默认关闭。最近一次命中可读取、调用、加入引用或作为
Context 使用；String 本身不可变，
要修改程序状态应替换拥有它的字段/local。引用与 Hook 会随 session 关闭而清理，并写入调试器
JSON/JSONL 快照 schema v5。部署回调仍使用 `JvmtiEventHandler`/`JvmtiMethodEvent`；同步
class-file transformer 仅适合需要返回字节码的场景，普通观察 Hook 应使用异步事件分发。

## 7. Agent 命令与异步调用

目标 agent 直接实现的命令可绕过控制端上下文层：

```java
import nhcm.jvmrtdp.protocol.CommandReply;

CommandReply reply = session.executeAgent("ping");
CommandReply timed = session.executeAgent("info", java.time.Duration.ofSeconds(5));

java.util.concurrent.CompletableFuture<CommandReply> future =
        session.executeAgentAsync("native");
```

使用 `executeAgentBatch(List<String>)` 可在一次协议请求中发送多个 agent 命令。`decompile`、`debugger` 和 `context` 等上下文命令必须使用 `session.execute` 或类型化 API。

## 8. 调试器与 JVMTI

```java
session.jvmti().configureDebugger(true);
session.jvmti().setBreakpoint(
        "com.example.Service", "run", "()V", 0, true);

JvmBreakpointCondition condition = JvmBreakpointCondition.receiver(serviceObject)
        .calledFrom("com.example.web.*", "dispatch*", "*");
session.jvmti().setBreakpoint(
        "com.example.Service", "run", "()V", 0, condition, true);

session.execute("debugger snapshot output/debugger.json json")
        .requireSuccess();
```

Capability 取决于 JVM 阶段。需要仅限 `OnLoad` 的能力时，应在目标启动时使用 `-agentpath`。动态连接不能强制开启 HotSpot 已不再报告为 potential 的能力。

## 9. 线程安全

- `session.execute` 会串行执行该会话的上下文命令。
- `executeAgentAsync` 和协议句柄支持并发 agent 请求。
- 除非 API 另有说明，上下文、工作区、远程对象和调试器操作应由调用方串行化。
- 不要在不同会话之间共享远程句柄。
- 工作执行期间关闭会话会使未完成操作失败。

## 10. 错误处理

- 进程发现和连接可能抛出 `InjectionException` 或平台/原生库加载错误。
- 嵌入式命令返回 `JvmRtdpCommandResult`；需要异常处理方式时调用 `requireSuccess()`。
- 类型化 API 会针对目标错误、成员缺失、句柄失效和不支持的 JVMTI 操作抛出运行时异常。
- 客户端、会话和可关闭远程句柄应始终使用 try-with-resources。
## 新增 library 调试与插桩 API

- `session.jvmti().setEventBreakpoint(...)`：方法进入、退出和异常事件断点。
- `stepOut(thread)`：运行到当前 Java frame 返回后，在 caller 的第一条字节码暂停。
- `setDebuggerLocal(...)`：修改暂停 frame 的 local。
- `forceEarlyReturn(...)` / `forceEarlyReturnVoid(...)`：提前返回并替换结果。
- `session.instrumentation()`：统一管理源码/JAR 部署、hook、class-file transformer、
  retransform 和 redefine。
- `session.instrumentation().bytecode()`：ASM 事务化字节码插入、删除、替换、批处理、
  return hook、预览以及 undo/redo。

abstract/interface 方法使用 `JvmEventBreakpointSpec.includingSubtypes()` 断到实现方法。
部署的事件处理器实现 `JvmtiEventHandler`；字节码转换器实现 `JvmtiClassFileTransformer`。
观察类 hook 优先用异步投递；需要同步修改 class bytes 的 transformer 使用同步投递。
所有 session、远程对象、deployment 和 callback handle 都应确定性关闭。

### ASM 字节码编辑

CLI、TUI 与 library 共用同一个 `JvmBytecodeEditor`，因此历史记录和断点 BCI 重定位保持一致：

```java
JvmBytecodeEditor editor = session.instrumentation().bytecode();
JvmBytecodePatch patch = JvmBytecodePatch.builder("com.example.Service")
        .insertBefore("value", "()I", 0,
                "LDC \"entered\" ;; INVOKESTATIC example/Trace log (Ljava/lang/String;)V")
        .replace("value", "()I", 8, "BIPUSH 42 ;; IRETURN")
        .build();

JvmBytecodePatchResult preview = editor.preview(patch);
JvmBytecodePatchResult installed = editor.apply(patch);
editor.undo("com.example.Service");
editor.redo("com.example.Service");
```

文本汇编以 `;;` 或换行分隔 JVM 指令。`applyBatch` 可先验证多个类补丁，再逐类安装，并在后续失败时尽力回滚。需要构造 `INVOKEDYNAMIC` 等高级节点时，可用 `editMethod(..., Consumer<MethodNode>)` 直接操作 ASM Tree。

`interceptReturns(class, method, descriptor, hookClass, hookMethod)` 会让正常 return 经过静态 hook。返回类型 `T` 对应 `(T)T`，`void` 对应 `()V`；hook 可记录或替换返回值，并且必须对被编辑类的类加载器可见，通常通过 `SAME_LOADER` 部署。

编辑器会使用目标 JVM 的类型层级重新计算 frame/max，重定义完整类，并迁移受管断点。HotSpot 仍不允许普通 redefine 改变字段、方法或继承结构。已经执行中的 frame 可能继续运行旧版本，新调用使用新字节码。

<!-- English LIBRARY.md is canonical. -->
