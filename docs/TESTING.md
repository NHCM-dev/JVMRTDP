# 端到端测试 · End-to-end tests

[文档导航](README.md) · [构建 JAR](BUILD.md) · [基础回归](ARCHITECTURE.md#verification) · [性能测量](PERFORMANCE.md)

[测试入口](../tests/e2e/run.py)用 `javac -g` 在临时目录编译[订单服务](../tests/e2e/OrderService.java)，从可执行 JAR 提取当前平台的原生库，启动时预加载它。测试只连接自己创建的子进程。完整场景会先用 CLI 调试，再用 TUI 重新连接同一进程，最后要求订单线程和 JVM 正常退出。

## 运行

先按[构建说明](BUILD.md)生成 `build/libs/JVMRTDP-<VERSION>.jar`。在仓库根目录运行，使用 Python 3.11+ 和完整 JDK 21 或 25。确认 `java` 和 `javac` 来自同一套 JDK。

Windows 的 TUI 测试需要 ConPTY。以下命令把额外依赖放在构建目录里。

```powershell
python -m pip install --only-binary=:all: --target build/terminal-test pywinpty==3.1.2
$env:PYTHONPATH = 'build/terminal-test'
python tests/e2e/run.py --report build/reports/e2e/windows.json
```

Linux 直接用标准库的 PTY。如果在 Windows 上交叉构建了[双平台 JAR](BUILD.md#portable)，可以在 WSL 中对同一文件运行以下命令。

```sh
python3 tests/e2e/run.py --report build/reports/e2e/linux.json
```

使用 `--only cli` 可省去终端依赖，仍会执行 SDK、MCP 和模型适配器测试。使用 `--only tui` 可单独重现界面问题，其中包含 F2 切换到 CLI 的步骤。macOS 的 CI 运行 `--only cli`，另由平台测试验证签名。

## 怎样判定通过

| 检查 | 预期行为 |
| --- | --- |
| CLI 与类解析 | 找到两个 `price` 重载，CFR、Procyon 和字节码均显示 `multiplyExact`。校验导出的 class、引用保存与释放、脚本分支和批处理。 |
| 调试 | `shop-worker` 在指定重载入口暂停。读取局部变量和栈帧，检查源码行对应乘法，独立计时线程继续前进。单步后跳出到调用者，再继续执行。 |
| 订单状态 | 4 × 250 分打九折，加预热的 100 分得到 1000 分。字段写入监视命中后累计到 1400 分。数量为零触发异常，订单被拒绝，收入不变。 |
| 断开与重连 | 在断点处执行 `back`，当前和下一笔订单各增加 50 分。TUI 重连后继续下单，F7 单步、F8 恢复。按 Q 断开后还要再完成一笔订单，完整场景最终收入为 1780 分。 |
| [诊断接口](../tests/e2e/diagnostics.py) | 比对 JSON、JSONL、Python SDK 和 MCP 的断点与调用栈。逐个调用 10 个离线工具，核对资源、提示模板和异常请求后的响应。实时 `runtime_stats` 在已连接的 CLI 中验证。 |
| [终端交互](../tests/e2e/terminal.py) | 验证列表筛选、指定 PID、帮助、视图搜索、线程列表、窗口缩放、F2 后首条命令、上下文保留及退出。 |
| 模型适配器 | 本机 HTTP 模拟服务依次请求 `stops` 和 `stop_details`，根据结果回答暂停位置。检查原始快照中的测试局部变量标记未进入工具响应和模型请求。无需密钥或外部服务。 |

`--report` 只在本轮全部通过后写出 JSON。核对进程退出码和报告里的 `jarSha256`，避免把以前的结果当作本轮报告。临时目录随测试退出清理，报告仅保留测试所需的诊断元数据。

## 覆盖边界

另跑[平台测试](ARCHITECTURE.md#verification)覆盖动态加载、关闭 PerfData 和 JAR 预加载，运行 `python sdk/smoke.py` 检查 Node.js 和 Python SDK。终端测试核对按键、文本和业务结果，无法判断所有字体、配色及终端模拟器上的视觉效果。模拟模型验证协议和工具调用流程，不能评估真实模型的回答质量。
