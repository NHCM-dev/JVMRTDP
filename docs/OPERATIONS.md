# Running locally · 连接与排障

[Docs](README.md) · [Native builds](BUILD.md) · [Commands](COMMANDS.md) · [命令参考](COMMANDS_ZH.md)

## First session · 首次连接

The session uses TCP on `127.0.0.1` with a per-session token. Run both processes under the same authorized OS account, in the same OS and PID namespace. A Windows JVM and a WSL JVM are separate environments even when both read the same JAR. Start the controller using a full JDK with `jdk.attach`. On JDK 8 add `lib/tools.jar` to the controller classpath and launch `nhcm.jvmrtdp.JVMRuntimeDump` directly. For new setups use JDK 21.

目标应用和控制端使用同一授权账户、同一操作系统和 PID 命名空间。Windows 下用 Windows 的 `java`，WSL 下用 Linux 的 `java`。先在一个可随时重启的测试应用上验证。

```sh
java -jar build/libs/JVMRTDP-3.0.0.jar --cli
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

### Empty process list · 进程列表为空

On JDK 9+ the controller supplements the provider list with Java launchers named `java` or `javaw` (including `.exe`) belonging to the same account. Entries marked `[candidate]` lack provider confirmation. No attachment occurs during discovery. An embedded JVM with a custom executable name and no performance data may still be absent. Use `P` in the TUI or `attach <pid>` in the CLI for a known, authorized PID. Both use the same JDK Attach checks.

- 列表为 `0/N` 时按 `Esc` 取消过滤。列表为 `0/0` 时按 `R` 刷新，检查是否使用完整 JDK 和相同的操作系统账户。Git Bash 中运行 Windows 的 java.exe 可以发现 Windows JVM，WSL 中的 Linux JDK 只能发现本侧进程。
- 关闭性能计数器的 Java 进程可能只显示为 `[candidate]`。请核对 PID，连接是否获准由目标 JVM 和 JDK Attach 决定。
- 若显示缺少 `jdk.attach` 或 `tools.jar`，请用完整 JDK 21 启动控制端。JDK 8 不提供 ProcessHandle 补充扫描。
- 升级版本后应重启之前加载过旧代理的测试进程，同时更新预加载库。新调试轮询依赖对应版本的原生方法。

## Agent lifecycle · 加载策略

Dynamic loading and startup JVMTI capabilities are independent. [JEP 451](https://openjdk.org/jeps/451) explains JVM warnings and the policy for dynamic agents. For owned test applications on modern JDKs, explicitly authorize dynamic agents at launch with `-XX:+EnableDynamicAgentLoading` if required. Recent JDKs may separately report restricted JNI access. Review the JVM's native access policy before granting native access to unnamed modules. Never weaken a production JVM's policy to make a test pass.

动态加载只能申请当前 JVM 仍允许的 capability。需要启动期能力时，把同一构建的原生库通过绝对路径传给目标 JVM，保留规范文件名。之后仍须通过 JDK Attach 建立 Java 会话。`-agentpath` 本身不会启动控制端或绕过禁止动态加载的策略。

```powershell
$lib = (Resolve-Path build/native-install/natives/windows-x86_64/jvmrtdp-agent.dll).Path
java "-agentpath:$lib" -jar application.jar
```

```sh
lib="$PWD/build/native-install/natives/linux-x86_64/libjvmrtdp-agent.so"
java "-agentpath:$lib" -jar application.jar
```

For the Windows-to-Linux build, the Linux path starts with `build/cross/natives/`. On macOS select the signed dylib described in [Build](BUILD.md#macos). Existing startup options such as `break-main=com.example.App` and `break-clinit=com.example.Component` follow the library path after `=`. Use startup stops only in a controlled test. Confirm that you can connect and resume the thread first.

## Troubleshooting · 常见问题

| Symptom | Check |
| --- | --- |
| `NoClassDefFoundError` or missing provider | Run with a full JDK. Check `java --list-modules` for `jdk.attach` on JDK 9+. |
| `ps` 为空或找不到进程 | 检查系统、用户、容器命名空间、JDK provider 和应用是否仍在运行。 |
| Attach denied | Check the owner-approved launch policy, target logs and JDK compatibility. If attachment is disabled, use an exported snapshot. |
| `Missing native resource` | 用 `jar tf` 检查目标架构目录是否存在。重新打包后重启测试 JVM。 |
| `UnsatisfiedLinkError` | Check architecture, dependent libraries, target temporary directory permissions and the host's signing policy. For Linux use `ldd` on your own build. |
| `capability is not potential` | 运行 `jvmti capability-status`，检查启动阶段。详情见 [JVMTI 支持范围](JVMTI-API-COVERAGE_ZH.md)。 |
| Garbled TUI or redirected input | Use a UTF-8 terminal with a real TTY, or `--cli` for pipes. |
| Session disconnects after changing builds | Restart the target to clear cached agent classes and native bindings. Keep controller and agent revisions aligned. |

Debugger snapshots may include sensitive values. Review and redact before sharing. Avoid leaving a JVM paused or frozen. Resume debugger-owned stops and release references before closing a session.
