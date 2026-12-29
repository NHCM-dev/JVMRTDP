# JVMRTDP 3.0.0

[中文](README_ZH.md) · [Documentation](docs/README.md) · [MCP and LLMs](docs/LLM.md)

Explore local HotSpot JVMs from a terminal or Java. Inspect classes, bytecode, threads and debugger state, or query saved snapshots offline.

| Target | Native library | Status |
| --- | --- | --- |
| Windows x64 | `jvmrtdp-agent.dll` | Tested on JDK 21 |
| Linux x64 | `libjvmrtdp-agent.so` | Tested on Ubuntu under WSL2, JDK 25 |
| macOS arm64 / x64 | `libjvmrtdp-agent.dylib` | [Build and signing](docs/BUILD.md#macos), pending validation |

## Start here

Use a full JDK 21 to run the controller. Building also requires JDK 8, CMake and a C++17 compiler. Run `sh gradlew build` on Linux/macOS or `.\gradlew.bat build` on Windows. The default build includes the host library. See [multi-platform packaging](docs/BUILD.md#portable) to bundle several platforms in one JAR.

```sh
java -jar build/libs/JVMRTDP-3.0.0.jar --tui
java -jar build/libs/JVMRTDP-3.0.0.jar --cli
java -jar build/libs/JVMRTDP-3.0.0.jar tool snapshot_summary --snapshot examples/diagnostics.json
```

Use `/` to filter JVMs, `P` to enter a PID, `Enter` to connect, `Ctrl+P` to change views and `?` for shortcuts. In the CLI, start with `ps`, then `attach <pid>`, `stats` and `back`.

Only connect to JVMs you are authorized to debug. Live operations can pause threads and modify application state. [JDK Attach requirements and troubleshooting](docs/OPERATIONS.md) apply.

[Commands](docs/COMMANDS.md) · [Java API](docs/JAVA-API.md) · [Scripting](docs/SCRIPTING.md) · [Tools and SDKs](docs/TOOLS.md)
