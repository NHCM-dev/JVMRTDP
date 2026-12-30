# End-to-end tests

[Documentation](README.md) · [Build](BUILD.md) · [Platform verification](ARCHITECTURE.md#verification) · [Performance](PERFORMANCE.md)

The [test runner](../tests/e2e/run.py) compiles the [order-service fixture](../tests/e2e/OrderService.java) in a temporary directory using `javac -g`, extracts the native library for the current platform from the executable JAR, and starts the fixture with that library preloaded. Tests connect only to the child process they create. The full scenario exercises the CLI, reconnects to the same fixture through the TUI, and verifies that the order worker and JVM exit normally.

## Running the suite

Follow the [build guide](BUILD.md) to produce `build/libs/JVMRTDP-<VERSION>.jar`. Run from the repository root with Python 3.11 or later and a full JDK 21 or 25. Ensure that `java` and `javac` come from the same JDK.

On Windows, TUI tests require ConPTY. Install the additional dependency into the build directory:

```powershell
python -m pip install --only-binary=:all: --target build/terminal-test pywinpty==3.1.2
$env:PYTHONPATH = 'build/terminal-test'
python tests/e2e/run.py --report build/reports/e2e/windows.json
```

Linux uses the standard-library PTY implementation. If you have built a [dual-platform JAR](BUILD.md#portable) on Windows, you can run the Linux test against that same file from WSL.

```sh
python3 tests/e2e/run.py --report build/reports/e2e/linux.json
```

Use `--only cli` to skip the terminal dependency while retaining diagnostic SDK, MCP, and model-adapter checks. Use `--only tui` to isolate terminal interaction issues, including the transition to the CLI with F2. For macOS, start with `--only cli` and run the separate platform signature checks; macOS runtime validation is still pending.

Run `python tests/e2e/startup.py` separately with the same JAR (use `python3` on Linux). It compiles [StartupDemo](../examples/StartupDemo.java), verifies the two stops in order, checks the `breakclinit` alias, checks `-agentlib` with a temporary library search path, and exercises the entry, exit and exception filters. Each run must reach `READY 25` and exit.

## Acceptance criteria

| Check | Expected behavior |
| --- | --- |
| Expressions | Bind strings and integers, select overloads, call an inherited method on a new StringBuilder, write and read the cart field, then release all variables. |
| CLI and class analysis | Find both `price` overloads; CFR, Procyon, and bytecode output show `multiplyExact`. Verify exported class data, reference lifecycle, script branches, and batch execution. |
| Debugger | The fixture's `shop-worker` pauses in the selected overload. Stack and local metadata identify the multiplication line while the independent timer advances. Stepping, stepping out, and continuing succeed. |
| Order state | The fixture verifies revenue of 1,000 cents after the discounted order and warm-up, and 1,400 cents after the field-watch scenario. A zero-quantity order is rejected without changing revenue. |
| Disconnect and reconnect | The fixture continues processing after disconnects and completes the full scenario with 1,780 cents in revenue. |
| [Diagnostic interfaces](../tests/e2e/diagnostics.py) | Compare JSON, JSONL, Python SDK, and MCP stop/frame data. Exercise all ten offline tools, resources, prompts, and recovery from invalid requests. Verify live statistics in the fixture's CLI session. |
| [Terminal interaction](../tests/e2e/terminal.py) | Verify mouse buttons, tab clicks, wheel and Shift + wheel routing, inspector focus, filtering, PID entry, help, view search, thread listing, resizing, command drawer editing, F2 switching, Ctrl+C, completion, history, context preservation, stepping and exit. |
| Model adapter | A local mock HTTP service queries the stops and stop details. The test verifies that a fixture-local marker does not appear in projected tool responses or model requests. No API key or external service is required. |

The runner writes the JSON report specified by `--report` only after all selected checks pass. Check the process exit code and the report's `jarSha256` to avoid mistaking a previous report for a current result. Temporary directories are cleaned up when the test exits; the report retains the diagnostic metadata needed for validation.

## Coverage limits

Run the [platform checks](ARCHITECTURE.md#verification) separately to cover dynamic loading, disabled PerfData, and native-library preloading. Run `python sdk/smoke.py` to check the Node.js and Python SDKs. Terminal tests verify keys, text, and fixture results, not the appearance of every font, color scheme, or terminal emulator. The mock model checks the protocol and tool-calling flow, not the quality of a real model's answers.
