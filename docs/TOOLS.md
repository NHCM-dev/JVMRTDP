# Diagnostic tools, MCP and model integration

[Docs](README.md) · [Connecting](OPERATIONS.md) · [LLM guide](LLM.md)

## First query

Build the project first: run `.\gradlew.bat build` on Windows or `sh gradlew build` on Linux/macOS, from the repository root. The following examples use PowerShell. These commands use a [synthetic snapshot](../examples/diagnostics.json) and require no attached session or model.

```powershell
$jar = 'build/libs/JVMRTDP-3.0.0.jar'
$file = 'examples/diagnostics.json'
java -jar $jar tools --snapshot $file
java -jar $jar tool snapshot_summary --snapshot $file
java -jar $jar tool threads --snapshot $file filter=worker limit=5
java -jar $jar tool frames --snapshot $file stop=0
java -jar $jar tool describe_type 'descriptor=([Ljava/lang/String;)V'
java -jar $jar tool methods --class-file build/classes/java/main/nhcm/jvmrtdp/JVMRuntimeDump.class filter=main
java -jar $jar tools --openai --snapshot $file
```

The sample contains two threads. The breakpoint stopped `worker-1` in `demo.Queue.poll()I` at source line 24, BCI 2. To use your own data, run `debugger snapshot capture.json json` in an attached target shell and point `$file` to the resulting file.

| Input | Tools | Scope |
| --- | --- | --- |
| Default | `build_info`, `describe_type`, `check_script` | Version, descriptors and .jrd syntax |
| `--snapshot` | `snapshot_summary`, `threads`, `stops`, `stop_details`, `frames` | v5 JSON or JSONL. Pass an index from `stops` as the `stop` argument for `frames` |
| `--class-file` | `class_summary`, `methods` | Metadata without class loading |
| Attached Java or target CLI session | `runtime_stats` | Heap, threads, class counts and uptime |

- Select inputs on each invocation. `tools --json` emits MCP definitions and `tools --openai` emits Chat Completions function definitions.
- `tool <name>` accepts key=value pairs, a single JSON object or `-` for UTF-8 JSON on stdin. Success produces one JSON object. Invalid arguments exit with 2 and runtime or I/O errors with 1. Diagnostics go to stderr.
- Filter rows by substring with `filter`. Pages default to 20 rows with a maximum `limit` of 50. Pass `nextOffset` as `offset` until omitted. Text metadata is clipped to 512 UTF-16 units.
- `java -jar $jar check workflow.jrd` checks instruction structure, duplicate branches and jump labels without execution. It leaves variable resolution, embedded commands and remote types to runtime.
- In the target CLI, use `tools` for available queries and `tool runtime_stats` for JSON. Use `stats` for a human-readable summary.

## MCP

Merge the following entry into the client configuration and adjust the absolute paths. The [stdio server](https://modelcontextprotocol.io/specification/2025-11-25/basic/transports) uses one UTF-8 JSON-RPC message per line, supports initialization, ping, tool discovery and invocation, and exits on EOF.

```json
{
  "mcpServers": {
    "jvmrtdp": {
      "command": "java",
      "args": [
        "-jar", "D:/projects/JVMRTDP/build/libs/JVMRTDP-3.0.0.jar",
        "mcp", "--snapshot", "D:/projects/JVMRTDP/examples/diagnostics.json"
      ]
    }
  }
}
```

Select up to one snapshot and one class file, each at most 16 MiB. Restart the MCP server to reload them. Tool arguments cannot select paths, attach processes or execute commands. Projections exclude raw snapshots, locals, object values, return values and captured strings. Names and locations can still be sensitive.

## Ask a model

Configure a Chat Completions endpoint that supports [function calling](https://developers.openai.com/api/docs/guides/function-calling). Supply a full HTTPS URL or a loopback HTTP URL. Set `JVMRTDP_LLM_KEY` in the environment if a bearer key is required.

```powershell
$env:JVMRTDP_LLM_URL = 'http://127.0.0.1:1234/v1/chat/completions'
$env:JVMRTDP_LLM_MODEL = 'your-tool-capable-model'
java -jar $jar ask --snapshot $file 'Which thread stopped and where?'
```

The built-in adapter sends the question, tool definitions and requested results to the configured endpoint only when invoked. MCP clients manage their own model connections. Each question allows four tool rounds and eight calls. Connect and read timeouts are 10 and 60 seconds. `ask --json` returns `answer`, `rounds` and `calls`. See [model traces and MCP prompts](LLM.md). Answers are displayed as text.

## SDKs

Maven metadata declares Gson 2.14.0, ASM, and JLine dependencies. For a file-based library dependency, see the [library installation guide](LIBRARY.md#1-install). Use `session.tools()` for live metrics in an existing Java session. A dedicated host can call `new McpServer(tools).serve(System.in, System.out)` with stdout reserved for protocol traffic. A custom `DiagnosticChat.Model` returns an assistant message object.

```java
import nhcm.jvmrtdp.api.tools.JvmTools;
import nhcm.jvmrtdp.api.tools.Json;
import nhcm.jvmrtdp.api.tools.McpServer;
import java.nio.file.Paths;

JvmTools tools = new JvmTools().withSnapshot(Paths.get("examples/diagnostics.json"));
System.out.println(tools.call("frames", Json.object("stop", 0)));
```

The standard-library clients start one JVM per query and reread inputs. Keep files stable while paging. Both provide `tools`, `call`, `rows`, `ask`, `mcp` and `ToolError`. The default timeout is 30 seconds. Increase the constructor option `timeout` for slow model responses, in seconds for Python 3.9+ or milliseconds for Node.js 18+. Node includes [TypeScript declarations](../sdk/node/jvmrtdp.d.mts).

```python
from sdk.python.jvmrtdp import Client

client = Client("build/libs/JVMRTDP-3.0.0.jar", snapshot="examples/diagnostics.json")
print(client.call("snapshot_summary"))
for row in client.rows("threads", limit=1):
    print(row["name"])
print(client.mcp())
```

```js
import { Client } from "./sdk/node/jvmrtdp.mjs";

const client = new Client("build/libs/JVMRTDP-3.0.0.jar", { snapshot: "examples/diagnostics.json" });
for await (const frame of client.rows("frames", { stop: 0 })) console.log(frame);
console.log(await client.tools({ openai: true }));
```

Run `python sdk/smoke.py` after building to test both clients, MCP and a local mock model.
