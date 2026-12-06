# scripts · 工单域的手工验证脚本

这些脚本**不是自动化测试**（自动化测试在 `src/test/java`），而是对着一个跑起来的服务做端到端验证。
用法都默认后端在 `http://localhost:8080`。

| 脚本 | 验证什么 | 依赖 |
|---|---|---|
| `seed-demo-tickets.sql` | 清空并重灌 4 张演示工单（覆盖 4 个状态） | MySQL 客户端 |
| `verify-ticket-concurrency.ps1` | 并发 resolve：一个 200、一个 409 | PowerShell |
| `verify-ticket-ops.ps1` | 列表 scope、事件时间线、运营统计 | PowerShell |
| `verify-ticket-actions.py` | 回复 / 转交 / 重开（用 Python 发 UTF-8，避免 PS 5.1 中文变 `?`） | Python 3 |

## 为什么有 .ps1 也有 .py

PowerShell 5.1 的 `Invoke-RestMethod` 默认按 Latin-1 发 body，中文会变成 `????` 落库。
凡是会写中文的用例（回复内容、转交原因）一律用 Python；只读或纯状态流转的用 PowerShell 更顺手。

`verify-ticket-ops.ps1` 里所有表格输出都经过 `Out-String`，否则 PS 5.1 会和 `Write-Host` 抢管道报
`out-lineoutput ... 无效`。
