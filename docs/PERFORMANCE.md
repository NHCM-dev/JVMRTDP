# Performance checks

[Docs](README.md) · [Build](BUILD.md) · [Operations](OPERATIONS.md)

## Reproduce locally

Build the JAR first. Use the same full JDK 21 for `javac` and `java`. The [probe](../tests/PerformanceProbe.java) launches a disposable child, checks that discovery finds it, then measures three connections to that child. No existing process is selected. A failed assertion or abnormal exit invalidates the run.

Run the following commands in Windows PowerShell. The third probe invocation uses a preloaded native library and exercises the debugger against the probe's own worker thread.

```powershell
$jar = "build/libs/JVMRTDP-3.1.0.jar"
javac -cp $jar -d build/bench tests/PerformanceProbe.java
java -cp "build/bench;$jar" PerformanceProbe
java -cp "build/bench;$jar" PerformanceProbe no-perf
java -cp "build/bench;$jar" PerformanceProbe debug build/native-install/natives/windows-x86_64/jvmrtdp-agent.dll
```

For Linux, change the classpath separator. Use `build/cross/natives` for the Zig output or `build/native-install/natives` for the native host build.

```sh
jar=build/libs/JVMRTDP-3.1.0.jar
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

## 3.0.0 local sample

A single preloaded run on the development machine gave the following medians. The same test measured reading active IDs and fetching complete state on a paused fixture. Both runs checked handle counts before and after the queries.

| Test environment | Stop IDs | Full paused state | Root package |
| --- | ---: | ---: | ---: |
| Windows x64, JDK 21 | 0.557 ms | 0.985 ms | 2.019 ms |
| Ubuntu WSL2 x64, JDK 25 | 0.419 ms | 0.735 ms | 1.156 ms |

These figures compare operations within the same release. In a separate Windows dynamic-loading run, the median discovery time was approximately 97 ms, and the slowest of five samples was approximately two seconds. The three connection times were approximately 693, 1083, and 59 ms. Supplemental launcher discovery adds scanning overhead. These are historical local measurements, not performance guarantees.

## Cache and lifetime

- Attaching to a specified PID does not repeat full discovery. On Windows, excluded process identities are cached for at most ten seconds. JDK 8 uses only the Attach provider.
- Loaded-package names are cached per session for at most one second and refreshed when class load/unload counts change. Symbol searches keep at most one archive open and close it when the search ends.
- Debugger polling initially requests only active stop IDs, fetching full state when a new stop appears. The step-wait interval increases from 2 ms to 40 ms. Snapshot references are released in batches of at most 256.
- Debug mode checks retained-object counts before and after queries and verifies that handle counts return to baseline after the thread resumes and snapshots are released. See [verification](ARCHITECTURE.md#verification) for interactive checks.
