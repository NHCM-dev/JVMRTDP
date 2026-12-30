# JVMRTDP shell handbook

[Documentation](README.md) · [Full syntax, options and debugger indices](COMMANDS.md) · [Startup and capabilities](OPERATIONS.md)

Use a terminal for line editing. In a target view Ctrl+K opens the command drawer. Enter runs a line, PgUp and PgDn scroll output, Esc cancels input, and F2 opens the full prompt. Up and Down recall commands, Left and Right edit, Home and End jump, Tab completes, Ctrl+R searches and Ctrl+L clears the screen. Ctrl+C cancels an unfinished line. Ctrl+D on an empty line ends the prompt. History stays in memory for the session. Start a sensitive command with a space to omit it. Piped input remains line-oriented and emits no prompt or terminal styling.

## Launcher

Run these commands from your operating system's terminal. Put `java -jar build/libs/JVMRTDP-3.1.0.jar` before each example. Use `help mcp` or `mcp --help` for a single topic. The [tools guide](TOOLS.md) covers input schemas, model configuration and MCP clients.

| Command | When to use it | Try | What to expect |
| --- | --- | --- | --- |
| `--help` | Find an entry point before opening a session. | `--help` | Lists the available modes. Use help followed by a command name for details. |
| `--version` | Confirm which executable is on disk. | `--version` | Prints the controller version and exits. Use version in a connected prompt to compare both ends. |
| `--cli` | Work line by line or run commands from a pipe. | `--cli` | Opens the local prompt. In a pipe the prompt and editor are disabled. End input to exit. |
| `--tui` | Browse local test processes and inspect a live session. | `--tui` | In a terminal, type P and the PID of your own fixture. F2 switches to the shell. |
| `ps` | Find the PID for a test process before attaching. | `ps` | Prints PID, uptime and available main class or JAR information once. Also accepts list. |
| `attach` | Open a session directly for a known test PID. | `attach 12345` | Replace 12345 with the local PID. With this standalone entry point, back ends the program. Also accepts inject. |
| `tools` | Discover queries for a file without connecting to a JVM. | `tools --snapshot examples/diagnostics.json` | Lists the snapshot tools. Add --json or --openai for machine-readable definitions. |
| `tool` | Query a known input with structured output. | `tool frames --snapshot examples/diagnostics.json stop=0` | Returns JSON for the first stop. Use tool stops on the same file to see valid indices. |
| `check` | Validate a script before opening a session. | `check workflow.jrd` | Checks script structure without running it. Type and variable errors may still occur at runtime. |
| `mcp` | Give a local MCP client access to a selected diagnostic file. | `mcp --snapshot examples/diagnostics.json` | Configure the client to launch the process with absolute paths. It reads JSON-RPC on stdin and exits on EOF. |
| `ask` | Ask a configured model about a reviewed sample file. | `ask --snapshot examples/diagnostics.json "Which thread stopped?"` | Sends the question and requested tool results to the configured endpoint. Use --json to inspect the calls. |

## Controller

Run `java -jar build/libs/JVMRTDP-3.1.0.jar --cli`. At `jvmrtdp>` use `ps`, then replace 12345 with the PID of your own test JVM. `help name` and `name --help` open the same command card.

| Command | When to use it | Try | What to expect |
| --- | --- | --- | --- |
| `ps` | Identify your own running test JVM before connecting. | `ps` | The first column is the PID. A candidate label alone does not identify an application. |
| `attach` | Start a session with a local JVM under the same account. | `attach 12345` | The prompt changes to target. If denied, verify the JDK and the target's attach policy. |
| `tools` | Discover offline queries for a chosen file at the controller prompt. | `tools --snapshot examples/diagnostics.json` | Only commands supported by those inputs are listed. Use tool followed by a name to query. |
| `version` | Check the running build before troubleshooting a mismatch. | `version` | The controller shows its build. In a session compare agent and protocol versions too. |
| `help` | Explore the commands available at the current prompt. | `help version` | A command card includes the example, aliases and accepted arguments. In a target use help syntax for literals. |
| `clear` | Clean up the visible terminal without disconnecting. | `clear` | The screen clears. History, variables and breakpoints remain. Ctrl+L also redraws an edited line. |
| `history` | Recall previous input from this session. | `history` | Entries are numbered. Use history clear to forget them or Ctrl+R to search. |
| `tui` | Switch to the full-screen interface. | `tui` | In a target the context and variables survive. F2 returns to the prompt. |
| `exit` | End the entire controller. | `exit` | The session closes. To keep the controller open use back in the target prompt. |

## Values and expressions

After connecting to the example order service, try these lines individually. Expressions run in the selected JVM. A method can change state or block. Use only your own test objects. These examples use immutable strings.

```text
var label = "orders"
var count = label.length()
label = label.substring(1)
java.lang.Math.max(count, 10)
/vars
/drop count
/drop label
```

This is a limited expression grammar. Assignment accepts a quoted string, a decimal number, a boolean, null, another workspace variable, a field read or a single method or constructor call. Try `var buffer = new java.lang.StringBuilder()` and `buffer.length()`. Use a variable or literal for each argument. For a mutable example, run `var basket = new fixture.OrderService$Cart()`, then `basket.quantity = 4` and `basket.quantity` to read it back. A receiver can be a variable, `this` for the current object, or a fully qualified class for a static call. A trailing semicolon is optional. Calls match exact runtime types and primitive wrappers. For ambiguous overloads use an explicit descriptor. Nested Java syntax, imports, loops and arithmetic expressions are outside this grammar. Use a separate variable for an intermediate result. A binding such as `var original = label` retains its own handle to the same object, so dropping either name leaves the other usable. Assigning `object.field = value` writes an instance field on a workspace object. Local variable bindings retain handles until replacement, release or disconnect.

| Command | When to use it | Try | What to expect |
| --- | --- | --- | --- |
| `repl` | Name a value and use it in later calls without changing context. | `var label = "orders"` | Type label.length() to see 6. Reassign with label = "queue". Use /vars to inspect the workspace. |
| `/vars` | Check which workspace values are still retained. | `/vars` | Shows each name, display value and type. Prefix a name with $ to use it in a regular command. |
| `/methods` | Inspect public instance methods on a variable. | `/methods label sub` | Shows matching signatures. After this lookup or a call, type label.len and press Tab to complete label.length(). |
| `/drop` | Release a named workspace value when finished. | `/drop label` | The name is removed. Other handles and context bookmarks remain. |
| `context` | Select a class or object for subsequent operations. | `context class fixture.OrderService` | The prompt shows the new context. Use context back to return to the previous selection. |
| `stack` | Inspect navigation history before changing the selection. | `stack peek 0` | Index 0 represents the current selection. Use stack pop to return or stack clear to release history. |
| `references` | Keep the selected object available after navigation. | `references save cart strong` | Use references info cart to check it and references release cart when done. Strong handles prevent collection. |
| `value` | Inspect the current object after selecting it. | `value --deep 5` | Limits expansion to five entries. For large graphs start with plain value. |
| `field` | Navigate from an object into one of its fields. | `field status` | The field becomes the selection. Use read instead to keep the previous receiver selected. |
| `read` | Check a field without navigating away. | `read quantity` | Displays the value on the selected order. Use a declaring class qualifier if the field is hidden. |
| `resolve` | Preview a literal or existing workspace reference. | `resolve int:42` | Prints a typed value without moving the context. Quote strings containing spaces. |
| `invoke` | Select a specific overload on an object, such as a String. | `invoke substring (I)Ljava/lang/String; int:1` | Returns the suffix starting at index 1. Use class methods to verify the descriptor. |
| `static` | Access a member that belongs to a class. | `static invoke java.lang.Math max (II)I int:2 int:7` | The selected overload returns 7. The two I parameters are integers. |
| `construct` | Create a test object using a selected constructor. | `construct java.lang.StringBuilder ()V` | The new object becomes the context. Constructors execute application code. |
| `set` | After construct fixture.OrderService$Cart ()V, change the writable test field. | `set quantity int:4` | Verify with read quantity. Navigation does not undo writes. Check declared types first. |
| `array` | Explore the selected array with bounded output. | `array list 5` | Displays at most five elements. Use length before accessing a zero-based index. |

## Exploration and files

Examples using fixture.OrderService assume [the order fixture](../tests/e2e/OrderService.java) is running. Relative output paths belong to the controller's working directory.

| Command | When to use it | Try | What to expect |
| --- | --- | --- | --- |
| `package` | Explore the immediate children of a known package. | `package fixture` | Lists classes and child packages. Omit the name to start at the root. |
| `find` | Narrow a large loaded-class list using a glob. | `find class *Service --package fixture` | Look for OrderService. An empty result can mean the class has not loaded yet. |
| `class` | Inspect the selected class before choosing an overload. | `class methods static price` | Both price descriptors appear for OrderService. Use the full descriptor in debugger commands. |
| `bytecode` | Map a method to instruction offsets before setting a breakpoint. | `bytecode fixture.OrderService main ([Ljava/lang/String;)V` | The left column is a bytecode index, not a source line. Choose an instruction boundary. |
| `decompile` | Read reconstructed Java for a method. | `decompile method fixture.OrderService main ([Ljava/lang/String;)V --engine cfr` | Compare with --engine procyon if needed. Generated line numbers may differ from original source. |
| `dumpclass` | Save a class for offline method inspection. | `dumpclass fixture.OrderService OrderService.class` | Use tools --class-file OrderService.class in the controller after disconnecting. |
| `export` | Keep a command result for comparison. | `export stats.txt stats` | Writes readable output. Choose a fresh filename or use export append to keep earlier samples. |
| `script` | Run a reviewed .jrd workflow. | `script workflow.jrd` | Control flow and variables follow the scripting guide. Check syntax with the standalone check command first. |
| `batch` | Repeat a sequence of shell commands from a text file. | `batch checks.txt` | Put ping and stats on separate lines. Use script for loops and branches. |

## Debugger and diagnostics

Use a disposable test program. Load the agent at startup for early JVMTI capabilities. An all-thread index, paused thread index and source line are different values. Check the status after every step.

| Command | When to use it | Try | What to expect |
| --- | --- | --- | --- |
| `debugger` | Check a stop before choosing a frame. | `debugger status` | Reports the pause reason, thread and location. Use debugger frames 0 10 and debugger locals 0 0 for the first stop. |
| `/where` | Check whether the debugger has stopped a thread. | `/where` | Shorthand for debugger status. A suspended thread alone does not prove a deadlock. |
| `/break` | Stop at a known instruction in the order fixture. | `/break fixture.OrderService price (IILjava/lang/String;)I 0` | Submit an order from the fixture terminal. Clear with debugger breakpoints clear-all when finished. |
| `/frames` | Inspect callers at a pause. | `/frames 0 5` | Up to five frames for paused index 0. Depth 0 is the current method. |
| `/locals` | Inspect values in a paused Java frame. | `/locals 0 0` | Variable names require debug metadata. Compile the fixture with javac -g. |
| `/step` | Advance one instruction on a paused thread. | `/step 0` | Wait for a single_step event and check /where. Omitting the index selects 0. |
| `/out` | Return from the current method to its caller. | `/out 0` | Inspect the new frame and BCI. Another breakpoint may stop execution earlier. |
| `/continue` | Resume a thread after inspection. | `/continue all` | Without arguments resumes paused index 0. Persistent breakpoints can stop execution again. |
| `debug` | Inspect the identity and size of the selected object. | `debug` | Prints object metadata. Use debugger status for execution state. |
| `strings` | Check registered string diagnostics. | `strings list` | Lists existing watches. Inspect the selection before enabling any additional instrumentation. |
| `jvmti` | Verify whether a debugger operation is available. | `jvmti capabilities` | Check the required capability. Some can only be requested during JVM startup. |
| `code` | Review Java deployments in this session. | `code list` | Lists deployment identifiers. Review the deployment lifecycle in the command reference before loading code. |
| `stats` | Take a readable sample of runtime counters. | `stats` | Compare loaded classes, heap and live threads over time. A single sample cannot establish a leak. |
| `tool` | Read a structured sample in a connected session. | `tool runtime_stats` | JSON includes liveThreads and usedHeapBytes. Offline tools use explicitly supplied files. |
| `ping` | Check whether the command channel is responding. | `ping` | Expect pong. Use native to check the native bridge separately. |
| `echo` | Check how quotes and whitespace are parsed. | `echo "two words"` | Returns the supplied text. Avoid printing sensitive data. |
| `info` | Check the target and agent identity. | `info` | Use this after connecting and before a live operation. |
| `native` | Check the native library status. | `native` | When available, reports the bridge and JVMTI versions. If unavailable, check platform packaging. |
| `back` | Disconnect from one target and return to selection. | `back` | The target process remains alive. Use /back for the same action. |

## Debugger actions

Use `help debugger step`, `dbg step --help` or Tab after `debugger ` in a target session. For complete parameter lists see [debugger syntax](COMMANDS.md#9-debugger). Examples use the order service with debug information. Replace numeric indices after each stop. To inspect startup, see [the two-stop walkthrough](../README.md#tutorial-5--pause-during-initialization-and-at-main).

| Command | When to use it | Try | What to expect |
| --- | --- | --- | --- |
| `debugger status` | Check for suspended threads before stepping. | `debugger status` | Match the reason and method to the expected stop. Use its paused index for frames and locals. |
| `debugger enable` | Prepare to receive debug events. | `debugger enable` | Returns ok. Setting a managed breakpoint also enables debugging. |
| `debugger disable` | End an analysis session after clearing its watches and resuming threads. | `debugger disable` | Restores an active analysis freeze and disables debugger handling. Check the fixture for progress. |
| `debugger threads` | Identify a running worker for sampling. | `debugger threads` | Find shop-worker in the full list. Its index may change as threads start and exit. |
| `debugger locations` | Compare instruction positions of stopped threads. | `debugger locations` | Use the method descriptor and bytecode index to open the right method. |
| `debugger pause` | Stop one running thread by its full-list index. | `debugger pause 3` | Replace 3 with the worker index from threads. Use status to find its new paused index. |
| `debugger pause-all` | Inspect multiple threads in a disposable fixture. | `debugger pause-all` | Prints freeze results and current locations. Check skipped threads and use debugger thaw when done. |
| `debugger freeze` | Take a reversible pause for inspection. | `debugger freeze` | Shows the threads affected. Use freeze refresh to include newly created threads. |
| `debugger freeze-status` | Check which threads a freeze owns. | `debugger freeze-status` | Review the report before restoring. A thread may already have been paused before the freeze. |
| `debugger thaw` | Finish a freeze without losing earlier stops. | `debugger thaw` | Releases the threads owned by the freeze. Use status to confirm any remaining stops. Alias restore. |
| `debugger break` | Stop on the first instruction in the three-argument price overload. | `debugger break fixture.OrderService price (IILjava/lang/String;)I 0` | Send an order in the fixture terminal. A breakpoint may be pending until its class loads. |
| `debugger clear` | Remove a specific instruction breakpoint. | `debugger clear fixture.OrderService price (IILjava/lang/String;)I 0` | Use the exact descriptor and BCI used at registration. Resume a stopped thread separately. |
| `debugger breakpoints` | Review managed breakpoints before resuming. | `debugger breakpoints` | Check the class, descriptor and BCI. Use breakpoints clear-all only when all entries can be removed. |
| `debugger break-context` | Set a breakpoint relative to the selected OrderService class. | `debugger break-context price (IILjava/lang/String;)I 0` | Instance methods can be restricted to the selected receiver. Add caller details to narrow a hit. |
| `debugger clear-context` | Remove the corresponding context breakpoint. | `debugger clear-context price (IILjava/lang/String;)I 0` | Use the same context and caller conditions. Check breakpoints to verify removal. |
| `debugger frames` | Locate a paused Java frame. | `debugger frames 0 8` | Displays up to eight frames for stop 0. Depth 0 is the top frame. |
| `debugger stack` | Get a compact stack trace for a pause. | `debugger stack 0 8` | With two numbers, the first selects the stop. A single number limits the frame count at stop 0. |
| `debugger current` | Inspect instructions near the paused location. | `debugger current 0 0 4` | Shows a window of instructions at depth 0 with radius 4. Native frames may lack bytecode. |
| `debugger sample` | Inspect a running worker using the full thread list. | `debugger sample 3 0 4` | Substitute a fresh index from debugger threads. The sample describes one moment in time. |
| `debugger locals` | Check active locals at the top of a pause. | `debugger locals 0 0` | Shows names, slots and available values. Compile with javac -g to retain variable tables. |
| `debugger local-context` | Inspect a local through the context commands. | `debugger local-context 0 0 0` | Check the chosen local with value. Its frame is only valid while stopped. |
| `debugger local-set` | Change a verified integer local in a test frame. | `debugger local-set 0 0 0 int:2` | Verify the index and type first. Recheck locals before continuing. The write changes execution. |
| `debugger step` | Execute one instruction on the selected stopped thread. | `debugger step 0` | Wait for single_step and compare the BCI with the previous stop. A source line may contain many instructions. |
| `debugger step-out` | Return to the caller of a paused frame. | `debugger step-out 0` | Wait for step_out or an earlier breakpoint. Use frames to identify the caller. Alias finish. |
| `debugger run-to-line` | Resume to a mapped line from the CFR view. | `debugger run-to-line fixture.OrderService price (IILjava/lang/String;)I 4 0` | Uses the nearest available mapping. Check the reported BCI and clear the managed breakpoint afterwards. |
| `debugger continue` | Resume a selected pause after inspection. | `debugger continue 0` | Use continue all for all stops after thawing any freeze. A persistent breakpoint may fire again. |
| `debugger exception-break` | Find where the fixture rejects a zero quantity. | `debugger exception-break java.lang.IllegalArgumentException` | Submit a zero-quantity order. Inspect the throwing frame before continuing. |
| `debugger event-break` | Observe a method entry without choosing a bytecode offset. | `debugger event-break entry fixture.OrderService price (IILjava/lang/String;)I` | Use exit for completion events. Restrict the method to avoid repeated stops. |
| `debugger event-breakpoints` | List active entry, exit and exception filters. | `debugger event-breakpoints` | Use the current index to remove one filter. The clear-all option removes all managed event filters. |
| `debugger event-clear` | Remove an event filter after observing the desired hit. | `debugger event-clear 0` | Verify index 0 in event-breakpoints first. List again before removing another entry. |
| `debugger watch` | Trace writes to the fixture's integer revenue field. | `debugger watch write set fixture.OrderService revenue I` | Submit an order and inspect the writing frame. Replace set with clear to stop watching. |
| `debugger watches` | Review field watches separately from instruction breakpoints. | `debugger watches` | Shows registered watches. Use watches clear-all to remove every managed field watch. |
| `debugger snapshot` | Export a stopped test for offline tools. | `debugger snapshot capture.json json 8 0` | Writes a file on the controller. Review sensitive diagnostic data before sharing. Use jsonl for line-oriented output. |
| `debugger force-return` | Test an early return from a verified int method in a disposable fixture. | `debugger force-return 0 int:0` | Schedules a return on resume. This can skip cleanup and change application state. |
| `debugger force-return-void` | Test an early return in a void method. | `debugger force-return-void 0` | Requires a compatible top frame. Continuing skips the rest of the method, including normal cleanup. |
