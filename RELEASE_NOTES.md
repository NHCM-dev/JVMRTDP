# JVMRTDP 3.1.0

## 相比 3.0.0

- **鼠标操作**　悬停高亮，单击选择，双击打开。可直接点击标签页、按钮和补全项。滚轮滚动指针所在区域，Shift + 滚轮横向浏览。
- **交互式调试**　CLI 和 TUI 共享历史与变量。按 Ctrl+K 打开命令面板，直接尝试 `var s = "orders"`、`s.length()` 或 `/where`。用 `help debugger step` 查看操作示例。
- **修复**　改进终端切换时的按键处理，断开时释放调试器管理的暂停。修复 `-agentlib` 启动断点识别，增加 `breakclinit` 别名。

升级时一并更新 JAR 和预加载的原生库。[中文教程](README_ZH.md) · [鼠标与快捷键](docs/COMMANDS.md#mouse-controls)

## Changes since 3.0.0

- **Mouse controls** — Hover to highlight, click to select and double-click to open. Tabs, buttons and suggestions are clickable. Scroll the pane under the pointer or use Shift + wheel to pan.
- **Interactive debugging** — Share variables and history between the shell and the Ctrl+K drawer. Try `var s = "orders"`, `s.length()`, `/where` and `help debugger step`.
- **Fixes** — Improved terminal handoffs, released managed stops on detach and fixed startup stops with `-agentlib`. Added `breakclinit` as an alias for `break-clinit`.

Upgrade the JAR and any preloaded native library together. [Getting started](README.md) · [Mouse controls](docs/COMMANDS.md#mouse-controls)
