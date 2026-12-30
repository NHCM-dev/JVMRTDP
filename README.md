# JVMRTDP 3.1.0

[中文](README_ZH.md) · [Release notes](RELEASE_NOTES.md) · [Documentation](docs/README.md) · [Java API](docs/JAVA-API.md) · [MCP and LLMs](docs/LLM.md)

**A runtime inspection, debugging and diagnostics toolkit for local HotSpot JVMs.**

JVMRTDP lets you explore a running Java application from an interactive terminal or another Java program. It combines class and bytecode inspection, JVM runtime statistics, debugger views and offline analysis in one toolkit. The controller uses the JDK Attach API and a native JNI/JVMTI bridge.

## What can I use it for?

- **Application diagnostics:** examine heap usage, loaded-class counts, thread counts and uptime.
- **Runtime class exploration:** browse packages, classes, fields and methods, including JVM descriptors and bytecode.
- **Bytecode analysis:** inspect class files and view decompiled Java using the bundled decompiler implementations.
- **Interactive debugging:** examine stack frames, local variables and debugger state in a terminal interface.
- **Offline diagnostics:** analyze saved debugger snapshots or class files without connecting to a running JVM.
- **Integration:** embed the Java library, validate reusable scripts, or consume structured diagnostics through the CLI, Python/Node.js SDKs and MCP.

The standalone MCP server operates on explicitly selected offline inputs; it does not attach to processes or execute target commands.

## Platform support

| Target JVM | Native library | Validation status |
| --- | --- | --- |
| Windows x64 | `jvmrtdp-agent.dll` | Tested on JDK 21 |
| Linux x64 | `libjvmrtdp-agent.so` | Tested on Ubuntu under WSL2, JDK 25 |
| macOS arm64 / x64 | `libjvmrtdp-agent.dylib` | Build and signing configured; runtime validation pending |

These are tested configurations, not a guarantee of support for every JDK distribution or version. The controller is recommended to run on a full JDK 21. Windows and WSL are separate process environments.

## Build from source

### Requirements

- Git
- Full JDK 21 to run Gradle and the controller
- Full JDK 8 for compilation, `tools.jar`, JNI and JVMTI headers
- CMake 3.20 or newer and a C++17 compiler
- Windows: Visual Studio C++ desktop workload and Windows SDK
- Linux: GCC or Clang, with Make or Ninja
- macOS: Xcode command line tools and `codesign`

The Gradle wrapper is included; a separate Gradle installation is not required.

```sh
git clone https://github.com/NHCM-dev/JVMRTDP.git
cd JVMRTDP
```

Make sure `JAVA_HOME` points to JDK 21 and that Gradle can discover JDK 8.

**Linux / macOS**

```sh
sh gradlew -q javaToolchains
sh gradlew build
```

**Windows (PowerShell)**

```powershell
.\gradlew.bat -q javaToolchains
.\gradlew.bat build
```

Gradle compiles the Java sources and invokes CMake to build and package the host native library.

| Output | Purpose |
| --- | --- |
| `build/libs/JVMRTDP-3.1.0.jar` | Standalone executable JAR |
| `build/libs/jvmrtdp-3.1.0-library.jar` | Embeddable library (external dependencies required) |
| `build/native-install/natives/` | Installed host native libraries |

The default build packages the host platform. To bundle additional platforms, see [portable packaging with Zig](docs/BUILD.md#portable) and [macOS builds and signing](docs/BUILD.md#macos). Keep native libraries and Java code from the same revision.

## Quick start

Run these commands from the repository root after building:

```sh
java -jar build/libs/JVMRTDP-3.1.0.jar --version
java -jar build/libs/JVMRTDP-3.1.0.jar --help
java -jar build/libs/JVMRTDP-3.1.0.jar --tui
```

Use `--cli` instead of `--tui` for the interactive command shell. Running without arguments normally opens the TUI in an interactive terminal.

### Tutorial 1: Analyze an offline snapshot

No running Java application, model or live session is needed. The repository includes a synthetic snapshot at [examples/diagnostics.json](examples/diagnostics.json).

```sh
java -jar build/libs/JVMRTDP-3.1.0.jar tools --snapshot examples/diagnostics.json
java -jar build/libs/JVMRTDP-3.1.0.jar tool snapshot_summary --snapshot examples/diagnostics.json
java -jar build/libs/JVMRTDP-3.1.0.jar tool threads --snapshot examples/diagnostics.json filter=worker limit=5
java -jar build/libs/JVMRTDP-3.1.0.jar tool frames --snapshot examples/diagnostics.json stop=0
```

The fixture contains two threads and a debugger stop in `demo.Queue.poll()I` at source line 24 (bytecode index 2). Tool results are JSON, suitable for further processing. See the [diagnostic tools guide](docs/TOOLS.md) for inputs, filtering and pagination.

### Tutorial 2: Inspect your own Java test application

Create a file named `Demo.java` in a separate test directory:

```java
public class Demo {
    public static void main(String[] args) throws InterruptedException {
        System.out.println("Demo PID: " + ProcessHandle.current().pid());
        Thread.sleep(600_000L);
    }
}
```

With JDK 21, run `java Demo.java` in one terminal. In another terminal, from the JVMRTDP repository root, start the controller:

```sh
java -jar build/libs/JVMRTDP-3.1.0.jar --cli
```

At the interactive prompt:

```text
ps
attach <pid>
stats
tool runtime_stats
back
exit
```

Replace `<pid>` with the PID printed by your Demo application. `stats` presents a readable runtime summary, while `tool runtime_stats` returns JSON. `back` disconnects and returns to the controller; `exit` closes it. Stop the Demo process in its original terminal when finished.

Both processes must be running under the same authorized OS account and in the same OS/PID namespace. If attachment is denied, consult [connection requirements](docs/OPERATIONS.md) or use the offline tutorial instead.

### Tutorial 3: Navigate the TUI

Launch with `--tui`. Hover to highlight, click to select your test JVM and double-click to connect. Click a tab or footer button to use it. Scroll over a list, inspector or command output. Shift + wheel pans horizontally when the terminal forwards it. See [mouse controls and terminal support](docs/COMMANDS.md#mouse-controls).

| Key | Action |
| --- | --- |
| Up / Down | Move selection |
| Enter | Open the selected entry |
| / | Filter the current list |
| P (process list) | Enter a known PID |
| R (process list) | Refresh discovery |
| Ctrl+P | Find a target view |
| Ctrl+K | Toggle the command drawer |
| Tab / Shift+Tab | Switch views |
| Backspace | Return to the parent context |
| ? | Find shortcuts |
| F2 | Switch to the CLI |
| Q | Go back or exit |

The CLI and TUI share the target session. For the complete view and command reference, see [Commands](docs/COMMANDS.md).

### Tutorial 4 · Evaluate expressions in either interface

After attaching to the test JVM, enter these lines at the target prompt or press `Ctrl+K` in the TUI to open a command drawer below the current view. Both interfaces share workspace variables and input history.

```text
var label = "orders"
/methods label sub
var count = label.length()
label = label.substring(1)
java.lang.Math.max(count, 10)
/vars
/drop count
/drop label
```

The method list shows the substring overloads. Type `label.len` and press Tab to complete `label.length()`. The length is 6, the new label is `"rders"` and the static call returns 10. The expression grammar handles simple assignments and single calls. For ambiguous overloads, see `help invoke` to specify a descriptor. Calls and field writes can change application state.

- **CLI**  Use arrows to recall and edit, Tab to complete, Ctrl+R to search, Ctrl+C to cancel input and Ctrl+L or `clear` to redraw. Use `history clear` to forget previous commands.
- **TUI**  In the drawer use Tab for completion, PgUp / PgDn for output and Esc to cancel input. Ctrl+K hides the drawer.
- **Help**  Try `help repl`, `help debugger step` or `class --help`. See the [shell handbook](docs/SHELL.md) for worked examples.

### Tutorial 5 · Pause during initialization and at main

To catch startup events, preload the matching native agent in the **test JVM**. Build the project and run `javac -g -d build/demo examples/StartupDemo.java` from the repository root. In terminal A, choose the appropriate command for your platform.

**Windows x64 · PowerShell**

```powershell
$lib = (Resolve-Path build/native-install/natives/windows-x86_64/jvmrtdp-agent.dll).Path
java "-agentpath:${lib}=break-clinit=StartupDemo,break-main=StartupDemo" -cp build/demo StartupDemo
```

**Linux x64 · Bash**

```sh
lib="$PWD/build/native-install/natives/linux-x86_64/libjvmrtdp-agent.so"
java "-agentpath:${lib}=break-clinit=StartupDemo,break-main=StartupDemo" -cp build/demo StartupDemo
```

The fixture waits before printing `READY 25`. In terminal B run `java -jar build/libs/JVMRTDP-3.1.0.jar --cli`. Use `ps` to identify `StartupDemo` and enter `attach <pid>` with its actual PID.

1. Run `/where` to confirm the stop in `StartupDemo.<clinit>`. Inspect the stack with `/frames 0 5`.
2. Run `/continue all`, then `/where` to confirm the next stop in `StartupDemo.main`.
3. Run `/continue all` again. Terminal A should print `READY 25` and exit.

Both `break-clinit` (alias `breakclinit`) and `break-main` are one-shot stops. The class must have an actual initializer or a static `main(String[])` respectively. Use fully qualified class names and separate options with commas.

If the matching native directory is already on Windows `PATH` or Linux `LD_LIBRARY_PATH`, load by library name without a file prefix or extension.

```sh
java -agentlib:jvmrtdp-agent=break-main=StartupDemo -cp build/demo StartupDemo
```

This variant stops only at main. JDK Attach is still required for the controller. Zig places Linux output in `build/cross/natives/linux-x86_64/`. For macOS see [signing](docs/BUILD.md#macos). For `break-entry`, `break-exit` and `break-exception`, run the [two event examples](docs/OPERATIONS.md#filter-startup-events) with the same demo.

## Use JVMRTDP as a Java library

Publish the development build locally:

```sh
sh gradlew publishToMavenLocal
```

On Windows use `.\gradlew.bat publishToMavenLocal`.

Gradle (Kotlin DSL):

```kotlin
repositories {
    mavenLocal()
}
dependencies {
    implementation("nhcm.jvmrtdp:jvmrtdp:3.1.0")
}
```

List discoverable JVMs using the public API (no attachment):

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

See the [library guide](docs/LIBRARY.md), [Java API reference](docs/JAVA-API.md) and [library example](examples/library/LibraryExample.java) for more details.

## Project layout

| Path | Contents |
| --- | --- |
| `src/main/java/` | Controller, public API, agent, protocol and terminal interfaces |
| `CPPProjects/JVMRTDP/` | Native JNI/JVMTI bridge |
| `decompilers/` | Source-vendored decompiler implementations |
| `sdk/` | Python and Node.js diagnostic SDKs |
| `examples/` | Sample data and Java library example |
| `docs/` | Detailed guides and API references |
| `src/test/`, `tests/` | Unit tests and integration checks |
| `build.gradle`, `CMakeLists.txt` | Java packaging and native build configuration |

## Troubleshooting

| Problem | What to check |
| --- | --- |
| Gradle cannot find JDK 8 | Run the `javaToolchains` task; check the installed JDK paths. |
| No JVMs appear | Use a full JDK, verify the target is running in the same OS and account, and refresh. |
| Attachment is denied | Check the target's authorized attach policy; do not bypass it. |
| Missing native resource | Inspect the JAR contents and confirm the target OS/architecture is packaged. |
| Native library fails to load | Check architecture, dependencies and the host signing policy. |
| TUI display is corrupted | Use a UTF-8 terminal with a real TTY or switch to `--cli`. |

For additional details see [Build](docs/BUILD.md) and [Operations](docs/OPERATIONS.md).

## Documentation

| Topic | Guide |
| --- | --- |
| Build, cross-compile, package and sign | [Build](docs/BUILD.md) |
| Connect, operate and troubleshoot | [Operations](docs/OPERATIONS.md) |
| CLI, TUI and debugger | [Commands](docs/COMMANDS.md) |
| Java embedding and APIs | [Library](docs/LIBRARY.md) · [Java API](docs/JAVA-API.md) |
| Batch files and .jrd scripts | [Scripting](docs/SCRIPTING.md) |
| Offline queries and SDKs | [Tools](docs/TOOLS.md) |
| MCP and model integration | [LLM guide](docs/LLM.md) |
| Internals and validation | [Architecture](docs/ARCHITECTURE.md) · [JVMTI coverage](docs/JVMTI-API-COVERAGE.md) |
| Test suites and benchmarks | [Testing](docs/TESTING.md) · [Performance](docs/PERFORMANCE.md) |

## Operational notes

Only inspect JVMs you own or are explicitly authorized to debug. Live sessions load an agent; some debugger and instrumentation operations can pause threads or change application state. Start with a disposable test JVM. Agent code can remain loaded until the target exits. Review and redact diagnostic data before sharing it, and respect target JVM and OS security policies.

## License

JVMRTDP is distributed under the [MIT License](LICENSE). Bundled third-party components retain their respective licenses in [decompilers/](decompilers/).
