# Performance checks · 性能回归

[Docs](README.md) · [Build](BUILD.md) · [Operations](OPERATIONS.md)

## Reproduce locally

Build the JAR first. Use the same full JDK 21 for `javac` and `java`. The [probe](../tests/PerformanceProbe.java) launches a disposable child, checks that discovery finds it, then measures three connections to that child. No existing process is selected. A failed assertion or abnormal exit invalidates the run.

在 Windows PowerShell 中执行以下命令。第三次运行会用预加载的原生库测试调试器，暂停和恢复探针自己的工作线程。

```powershell
$jar = "build/libs/JVMRTDP-3.0.0.jar"
javac -cp $jar -d build/bench tests/PerformanceProbe.java
java -cp "build/bench;$jar" PerformanceProbe
java -cp "build/bench;$jar" PerformanceProbe no-perf
java -cp "build/bench;$jar" PerformanceProbe debug build/native-install/natives/windows-x86_64/jvmrtdp-agent.dll
```

For Linux, change the classpath separator. Use `build/cross/natives` for the Zig output or `build/native-install/natives` for the native host build.

```sh
jar=build/libs/JVMRTDP-3.0.0.jar
javac -cp "$jar" -d build/bench tests/PerformanceProbe.java
java -cp "build/bench:$jar" PerformanceProbe
java -cp "build/bench:$jar" PerformanceProbe no-perf
java -cp "build/bench:$jar" PerformanceProbe debug build/native-install/natives/linux-x86_64/libjvmrtdp-agent.so
```

## Interpreting measurements

| Metric | Work included |
| --- | --- |
| scan | Provider discovery and same-account Java launcher checks, five samples after warmup |
| attach #1 | JAR staging, JDK Attach, initial agent startup, native binding and handshake |
| attach #2 and #3 | New sessions on the already running fixture |
| root package | Repeated requests for the root of the loaded package tree, 25 samples |
| stats | Round trip and runtime statistics, 100 samples |
| paused probe | Active stop IDs only, 100 samples with a paused worker |
| paused states | Full stop metadata and release of remote references, 100 samples |

Use several independent runs on an idle host and record JDK, architecture and library mode. Separate cold and warm starts. Five scan samples make p95 the slowest measurement in that run. OS scheduling, JVM startup, local disk activity and the number of visible processes affect the results. This is a regression check, not a throughput or latency guarantee.

## 3.0.0 local sample · 本地样本

A single preloaded run on the development machine gave the following medians. The same test measured reading active IDs and fetching complete state on a paused fixture. Both runs checked handle counts before and after the queries.

| Test environment | Stop IDs | Full paused state | Root package |
| --- | ---: | ---: | ---: |
| Windows x64, JDK 21 | 0.557 ms | 0.985 ms | 2.019 ms |
| Ubuntu WSL2 x64, JDK 25 | 0.419 ms | 0.735 ms | 1.156 ms |

这是不同操作在同一版本内的比较。Windows 上另一次动态加载测试中，扫描中位数约 97 毫秒，五次中最慢约 2 秒。第一次连接耗时约 693 毫秒，后两次分别为 1083 和 59 毫秒。补充检查 Java 启动器会增加扫描开销。已知 PID 时可跳过进程列表，直接运行 `java -jar build/libs/JVMRTDP-3.0.0.jar attach <pid>`。

## Cache and lifetime

- PID 指定连接不再重复扫描所有进程。Windows 下短暂记住已经排除的进程身份，最多 10 秒。JDK 8 仅使用 Attach 提供者。
- 加载包名按会话缓存，类加载或卸载计数发生变化时刷新，最长保留一秒。符号搜索每次最多保持一个归档打开，搜索结束即关闭。
- 调试轮询仅请求暂停序号。发现新暂停后才抓取完整状态。单步等待由 2 毫秒逐渐增加至 40 毫秒。批量释放快照引用，每批最多 256 个。
- 调试模式检查查询前后保留的对象数，并确认恢复线程和释放快照后句柄数回到初值。交互验收见[验证步骤](ARCHITECTURE.md#verification)。
