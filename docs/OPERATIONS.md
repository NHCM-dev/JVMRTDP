# Running locally

[Docs](README.md) · [Native builds](BUILD.md) · [Commands](COMMANDS.md)

## First session

The session uses TCP on `127.0.0.1` with a per-session token. Run both processes under the same authorized OS account, in the same OS and PID namespace. A Windows JVM and a WSL JVM are separate environments even when both read the same JAR. Start the controller using a full JDK with `jdk.attach`. On JDK 8 add `lib/tools.jar` to the controller classpath and launch `nhcm.jvmrtdp.JVMRuntimeDump` directly. For new setups use JDK 21.

Use Windows `java.exe` for Windows targets and a Linux JDK for WSL targets. Start with a disposable application that you can safely restart.

```sh
java -jar build/libs/JVMRTDP-3.1.0.jar --cli
```

```text
ps
attach <pid>
native
ping
jvmti phase
stats
tool runtime_stats
back
exit
```

Replace `<pid>` with the PID of your test application. `native` should report a bridge version and JVMTI version. `ping` confirms protocol liveness only. `jvmti phase` typically returns `LIVE`. `stats` gives a readable sample and `tool runtime_stats` returns JSON. `back` disconnects. Agent classes and native code can remain loaded until the target restarts. The controller stages content-addressed JARs under `~/.cache/jvmrtdp-agent-jars` on Unix and in `jvmrtdp-agent-jars` under the Java temporary directory on Windows. Remove old copies only after the associated JVMs have exited.

`ps` uses the [JDK Attach provider](https://docs.oracle.com/en/java/javase/25/docs/api/jdk.attach/com/sun/tools/attach/VirtualMachine.html), which may omit embedded JVMs or runtimes without performance counters. An entry in the list does not guarantee attach permission. The controller does not query every JVM's properties during discovery. Window titles are unavailable, architecture can be `unknown` and `-` denotes unknown uptime.

### Empty process list

On JDK 9+ the controller supplements the provider list with Java launchers named `java` or `javaw` (including `.exe`) belonging to the same account. Entries marked `[candidate]` lack provider confirmation. No attachment occurs during discovery. An embedded JVM with a custom executable name and no performance data may still be absent. Use `P` in the TUI or `attach <pid>` in the CLI for a known, authorized PID. Both use the same JDK Attach checks.

- If the list shows `0/N`, press `Esc` to clear the filter. If it shows `0/0`, press `R` to refresh and verify that both processes use the same OS account and a full JDK. A Windows `java.exe` launched from Git Bash can discover Windows JVMs; a Linux JDK in WSL can only discover processes in its own environment.
- A Java process with performance counters disabled may appear only as a `[candidate]`. Verify the PID; the target JVM and JDK Attach provider determine whether attachment is permitted.
- If `jdk.attach` or `tools.jar` is missing, use a full JDK 21 to start the controller. JDK 8 does not support supplemental `ProcessHandle` discovery.
- After upgrading, restart test processes that loaded the previous agent and update preloaded libraries. Debugger polling depends on matching native methods.

## Agent lifecycle

Dynamic loading and startup JVMTI capabilities are independent. [JEP 451](https://openjdk.org/jeps/451) explains JVM warnings and the policy for dynamic agents. For owned test applications on modern JDKs, explicitly authorize dynamic agents at launch with `-XX:+EnableDynamicAgentLoading` if required. Recent JDKs may separately report restricted JNI access. Review the JVM's native access policy before granting native access to unnamed modules. Never weaken a production JVM's policy to make a test pass.

Dynamic loading can acquire only capabilities that the JVM still reports as potential. If an authorized test requires startup capabilities, use the same-build native library with its canonical filename. A Java session still requires JDK Attach; `-agentpath` neither starts the controller nor bypasses dynamic-loading restrictions.

```powershell
$lib = (Resolve-Path build/native-install/natives/windows-x86_64/jvmrtdp-agent.dll).Path
java "-agentpath:$lib" -jar application.jar
```

```sh
lib="$PWD/build/native-install/natives/linux-x86_64/libjvmrtdp-agent.so"
java "-agentpath:$lib" -jar application.jar
```

For the Windows-to-Linux build, the Linux path starts with `build/cross/natives/`. On macOS select the signed dylib described in [Build](BUILD.md#macos). Existing startup options such as `break-main=com.example.App` and `break-clinit=com.example.Component` follow the library path after `=`. Use startup stops only in a controlled test. Confirm that you can connect and resume the thread first.

### Startup breakpoints

Compile `examples/StartupDemo.java` with `javac -g -d build/demo examples/StartupDemo.java`. For the Windows or Linux path above, run `java "-agentpath:${lib}=break-clinit=StartupDemo,break-main=StartupDemo" -cp build/demo StartupDemo`. The library must match the architecture of the target JVM. Use either an absolute path or the short name on the command line.

To use the short name in PowerShell, set `$env:PATH = "$(Split-Path $lib);$env:PATH"` for the current terminal. In Bash on Linux, run `export LD_LIBRARY_PATH="$(dirname "$lib")${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"`. Then run `java -agentlib:jvmrtdp-agent=break-clinit=StartupDemo,break-main=StartupDemo -cp build/demo StartupDemo`. Keep only the intended build on the library search path. On macOS prefer the signed library's absolute path.

Connect from a second terminal with `java -jar build/libs/JVMRTDP-3.1.0.jar --cli`, `ps` and `attach <pid>`. Check `/where` for `<clinit>`, run `/continue all`, check `/where` for `main`, then resume again. The demo prints `READY 25`. Each stop triggers once. `breakclinit` is an alias for `break-clinit`. Use fully qualified class names. A class with only compile-time constants may lack a static initializer. A missing stop can also mean a mismatched class name or missing JVMTI capability. Inspect `native` and `jvmti capabilities` in the session.

### Filter startup events

Use one command at a time with the same `lib` and compiled demo. Quote the entire option to protect the method separator, parentheses and JVM descriptors from the shell.

```sh
java "-agentpath:${lib}=break-entry=StartupDemo#price#()I,break-exit=StartupDemo#price#()I" -cp build/demo StartupDemo
java "-agentpath:${lib}=break-exception=StartupDemoFailure" -cp build/demo StartupDemo --exception
```

- `break-entry` and `break-exit` take `Class#method#descriptor`. In the first example, attach to the waiting demo. Check `/where` and use `/continue all` at each pause. The second stop reports the return value 25. The descriptor `()I` selects the zero-argument method returning an int.
- `break-exception` takes the thrown exception's class pattern. In the second example the stop occurs in `main`, before the catch block. Resume to see `RECOVERED` and `READY 25`.
- These filters can match repeatedly. Keep them narrow, especially for method events. Use a new test JVM for each example. Use commas between options and keep semicolons inside reference descriptors.

## Troubleshooting

| Symptom | Check |
| --- | --- |
| `NoClassDefFoundError` or missing provider | Run with a full JDK. Check `java --list-modules` for `jdk.attach` on JDK 9+. |
| `ps` is empty or the process is missing | Check the OS, account, container/PID namespace, JDK provider, and whether the application is still running. |
| Attach denied | Check the owner-approved launch policy, target logs and JDK compatibility. If attachment is disabled, use an exported snapshot. |
| `Missing native resource` | Use `jar tf` to check that the target architecture is packaged. Rebuild the JAR and restart the test JVM. |
| `UnsatisfiedLinkError` | Check architecture, dependent libraries, target temporary directory permissions and the host's signing policy. For Linux use `ldd` on your own build. |
| `capability is not potential` | Check the current phase with `jvmti capability-status`. See [JVMTI API coverage](JVMTI-API-COVERAGE.md). |
| Garbled TUI or redirected input | Use a UTF-8 terminal with a real TTY, or `--cli` for pipes. |
| Session disconnects after changing builds | Restart the target to clear cached agent classes and native bindings. Keep controller and agent revisions aligned. |

Debugger snapshots may include sensitive values. Review and redact before sharing. Avoid leaving a JVM paused or frozen. Resume debugger-owned stops and release references before closing a session.
