# Architecture and verification

[Docs](README.md) · [Build](BUILD.md) · [Operations](OPERATIONS.md)

## Execution paths

```text
CLI / TUI / Java API
  -> JRDInjector -> JDK Attach -> JVMRTDPAgent.agentmain
  -> ServerHandle <-> authenticated IPv4 loopback <-> AgentServer
  -> TargetSession -> JNI / JVMTI services in the target JVM

tool / MCP / ask / SDK
  -> JvmTools -> typed arguments -> bounded metadata queries
  -> optional session.tools() -> runtime statistics
```

- [JRDInjector](../src/main/java/nhcm/jvmrtdp/tools/JRDInjector.java) retains the Java API name for source compatibility. The portable build uses the JDK provider for discovery and session setup. The old Windows injector and Visual Studio project files are historical sources outside the CMake graph.
- [NativePlatform](../src/main/java/nhcm/jvmrtdp/tools/NativePlatform.java) selects the OS and CPU resource **in the target**. [DLLSupport](../src/main/java/nhcm/jvmrtdp/tools/DLLSupport.java) extracts a private copy, or loads the same absolute path passed with `-agentpath`. Preloaded bindings are marked ready after native registration.
- [jnisupport.cpp](../CPPProjects/JVMRTDP/jnisupport.cpp) exposes startup and JNI entry points. The event worker has a shutdown signal on VM death because JNI unload is not guaranteed during process exit. A successful ping alone cannot catch shutdown regressions.
- [TargetSessionCoordinator](../src/main/java/nhcm/jvmrtdp/controllerside/tui/TargetSessionCoordinator.java) retains a single target context when switching interfaces. [JvmTools](../src/main/java/nhcm/jvmrtdp/api/tools/JvmTools.java) is the common tool registry. The standalone MCP server has no live target selected.

When changing platform-related code, keep the CMake installation paths, Gradle resource filters, and `NativePlatform` mappings consistent. Define the inputs, errors, and result bounds for new tools before sharing their implementation across the CLI, MCP, model adapter, and SDKs. Treat model output as data rather than executable target commands.

<a id="verification"></a>
## Verification

For the [end-to-end suite](TESTING.md), use Python 3.11+ and build the executable JAR first. It drives a temporary order service through the debugger, CLI, MCP and a real pseudo-terminal.

For the following SDK and platform checks, run from the repository root after building the JAR. Use Python 3.9 or later, Node.js 18 or later, and a full JDK 21.

```sh
python sdk/smoke.py
python tests/platform_smoke.py
python tests/platform_smoke.py --no-perf
python tests/platform_smoke.py --preload-jar
```

The SDK suite uses synthetic fixtures and a mock model on loopback. The platform suite starts its own temporary Java fixture, prefers IPv6 in the fixture JVM to test mismatched address preferences, discovers its PID, attaches twice, checks native status, ping, JVMTI phase, fixture method signatures, bytecode and statistics, then requires a clean target exit. It does not select another user's JVM. The `--preload-jar` check extracts the host library to a path with spaces. On macOS it also compares the installed and extracted binaries and verifies both signatures. Run the applicable checks locally on Windows, Linux, or macOS.

The `--no-perf` fixture disables JVM performance data. The test requires exactly one row for the child PID, verifies both connections and waits for normal termination. [Performance measurements](PERFORMANCE.md) cover the separate debugger probe and handle lifecycle.

To test a specific external library use `--preload`.

```powershell
python tests/platform_smoke.py --preload build/native-install/natives/windows-x86_64/jvmrtdp-agent.dll
wsl.exe -d Ubuntu -- python3 tests/platform_smoke.py
wsl.exe -d Ubuntu -- python3 tests/platform_smoke.py --preload build/cross/natives/linux-x86_64/libjvmrtdp-agent.so
```

```sh
python3 tests/platform_smoke.py --preload build/native-install/natives/macos-aarch64/libjvmrtdp-agent.dylib
```

Use `macos-x86_64` for Intel. Verify the dylib signature before packaging and after extraction, and test the actual distribution host's signing policy. In the target terminal, verify `/`, `Ctrl+P`, `?`, `F2`, resizing, and cursor restoration after exit. Automated tests do not cover every debugger operation or JVM distribution.
