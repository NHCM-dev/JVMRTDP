# JVMRTDP documentation · 文档导航

[English overview](../README.md) · [中文概览](../README_ZH.md) · [llms.txt](../llms.txt)

| Goal · 任务 | Guide · 入口 |
| --- | --- |
| Build a host library, cross-compile with Zig or sign a dylib · 构建、交叉编译与签名 | [Build](BUILD.md) |
| Start, connect, verify and diagnose failures · 连接与排障 | [Operations](OPERATIONS.md) |
| Understand the controller, agent and testing boundaries · 架构及验证 | [Architecture](ARCHITECTURE.md) |
| Reproduce the debugger, CLI, TUI and MCP tests · 订单服务端到端测试 | [Testing](TESTING.md) |
| Measure JVM discovery, attachment and debugger round trips · 性能与回归 | [Performance](PERFORMANCE.md) |
| Configure MCP or a model, design an agent workflow · 模型接入和工具选择 | [LLM guide](LLM.md) |
| Run a CLI query or use Python and Node.js · 工具、SDK 和参数 | [English](TOOLS.md) / [中文](TOOLS_ZH.md) |
| Use the TUI or target shell · 快捷键与命令 | [English](COMMANDS.md) / [中文](COMMANDS_ZH.md) |
| Write .jrd scripts · 编写脚本 | [English](SCRIPTING.md) / [中文](SCRIPTING_ZH.md) |
| Embed a client · 嵌入 Java 客户端 | [English](LIBRARY.md) / [中文](LIBRARY_ZH.md) |
| Look up APIs · Java API 参考 | [English](JAVA-API.md) / [中文](JAVA-API_ZH.md) |
| Check which events are available · JVMTI 能力 | [English](JVMTI-API-COVERAGE.md) / [中文](JVMTI-API-COVERAGE_ZH.md) |

To explore without attaching, run the [sample snapshot](../examples/diagnostics.json) through the [first query](TOOLS.md#first-query). 初次使用可以先跑[合成快照示例](TOOLS_ZH.md)，无需访问任何目标进程。
