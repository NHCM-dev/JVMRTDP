# 诊断工具、MCP 与模型接入

[文档目录](README.md) · [连接与排障](OPERATIONS.md) · [模型指南](LLM.md)

[English](TOOLS.md) | [中文](TOOLS_ZH.md)

## 从示例开始

在仓库根目录执行 `.\gradlew.bat build`，再运行下面的命令。示例使用[合成快照](../examples/diagnostics.json)，无需连接 JVM 或配置模型。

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

示例中有两个线程。`worker-1` 停在 `demo.Queue.poll()I` 第 24 行，BCI 为 2。要分析自己的快照，在已连接的目标会话中执行 `debugger snapshot capture.json json`，将 `$file` 改为该文件的路径。

| 输入 | 可用工具 | 用途 |
| --- | --- | --- |
| 默认 | `build_info`、`describe_type`、`check_script` | 版本、JVM 描述符、脚本语法与跳转标签 |
| `--snapshot` | `snapshot_summary`、`threads`、`stops`、`stop_details`、`frames` | 读取 v5 JSON 或 JSONL，`frames` 需要 `stops` 返回的 `index` 作为 `stop` |
| `--class-file` | `class_summary`、`methods` | 不加载类，仅读取类和方法元数据 |
| 已连接的 Java 或目标 CLI 会话 | `runtime_stats` | 堆、存活线程、类数量和运行时长 |

- `tools --json` 输出 MCP 工具定义，`tools --openai` 输出 Chat Completions 函数定义。工具列表取决于本次命令选择的输入。
- `tool <名称>` 接受 `key=value`、单个 JSON 对象或 `-` 从标准输入读取 UTF-8 JSON。成功输出一个 JSON 对象。参数错误返回 2，运行或 I/O 错误返回 1，错误写入 stderr。
- 列表接受 `filter`、`offset` 和 `limit`。默认每页 20 条，最大 50 条。将 `nextOffset` 传给下一次调用的 `offset`，直到响应中不再有该字段。文本元数据最多保留 512 个 UTF-16 单元。
- `java -jar $jar check workflow.jrd` 检查指令格式、重复分支、标签与跳转目标。检查不执行脚本，不验证目标变量、嵌入命令或远程类是否存在。
- 目标 CLI 输入 `tools` 查看会话工具，输入 `tool runtime_stats` 获取 JSON。原有 `stats` 仍输出可读文本。

在 Linux 或 macOS 可直接使用同一份 JAR。以下示例通过标准输入传递 JSON，避免 shell 重写引号。

```sh
jar=build/libs/JVMRTDP-3.0.0.jar
file=examples/diagnostics.json
echo '{"filter":"worker","limit":5}' | java -jar "$jar" tool threads - --snapshot "$file"
```

## MCP

把下面的条目合并到客户端配置中，按实际位置修改绝对路径。服务使用 [MCP stdio](https://modelcontextprotocol.io/specification/2025-11-25/basic/transports)，每行一个 UTF-8 JSON-RPC 消息。支持初始化、ping、工具发现和调用，标准输入结束即退出。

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

`--snapshot` 与 `--class-file` 可以同时使用，每种输入最多一个文件，单文件上限 16 MiB。MCP 启动时读取一次，更换文件后重启服务。模型只能查询已选数据，不能选择文件、连接进程或执行命令。对外工具不会输出局部变量、对象值、返回值、字符串 Hook 内容或原始快照。线程名、类名、方法名和源码位置仍可能敏感。

通过 `resources/list`、`resources/read` 获取构建信息、快照和类摘要。用 `prompts/list`、`prompts/get` 选择诊断模板。只会列出当前输入对应的资源与模板。[模型指南](LLM.md)包含完整示例。

## 模型问答

`ask` 使用支持[函数调用](https://developers.openai.com/api/docs/guides/function-calling)的 Chat Completions 兼容服务。先在本地启动服务，或填写受信任的 HTTPS 完整地址。需要鉴权时用环境变量 `JVMRTDP_LLM_KEY` 提供 Bearer 密钥。请勿把密钥写入命令或仓库。

```powershell
$env:JVMRTDP_LLM_URL = 'http://127.0.0.1:1234/v1/chat/completions'
$env:JVMRTDP_LLM_MODEL = 'your-tool-capable-model'
java -jar $jar ask --snapshot $file 'Which thread stopped and where?'
```

只有显式使用 `ask` 或 Java 模型适配器时，内置客户端才会向配置的端点发送问题、工具定义和模型请求的工具结果。使用 MCP 时由宿主客户端决定哪些数据发送给模型。每次问答最多 4 轮工具调用、8 次查询。连接超时 10 秒，单次读取超时 60 秒。使用 `ask --json` 获取 `answer`、`rounds` 和 `calls`。每项调用记录只包含工具名、是否成功和是否命中缓存。Python 使用 `ask_detailed`，Java 和 Node.js 使用 `askDetailed`。模型输出只作文本展示。

## Java、Python 与 Node.js

Java 库从 Maven 获取 Gson 2.14.0。手动使用 library JAR 时需补齐 Gson 和 ASM 依赖。已有 `JvmRtdpSession` 可通过 `session.tools()` 绑定实时统计。在专用进程中调用 `new McpServer(tools).serve(System.in, System.out)` 可提供同一目录，此时标准输出须专用于协议。自定义模型只需实现 `DiagnosticChat.Model`，返回 assistant 消息对象。

```java
import nhcm.jvmrtdp.api.tools.JvmTools;
import nhcm.jvmrtdp.api.tools.Json;
import nhcm.jvmrtdp.api.tools.McpServer;
import java.nio.file.Paths;

JvmTools tools = new JvmTools().withSnapshot(Paths.get("examples/diagnostics.json"));
System.out.println(tools.call("frames", Json.object("stop", 0)));
```

下列封装使用标准库，通过子进程调用 JAR，每次查询重新读取文件。遍历分页时请保持文件不变。Python 3.9+ 使用秒为超时单位，Node.js 18+ 使用毫秒，默认均为 30 秒。模型响应较慢时请提高构造参数 `timeout`。两者均提供 `tools`、`call`、`rows`、`ask`、`mcp`，失败抛出 `ToolError`。Node.js 另提供 [TypeScript 声明](../sdk/node/jvmrtdp.d.mts)。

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

完成构建后运行 `python sdk/smoke.py` 可验证两种语言封装、MCP 和本地模拟模型调用。
