# CLAUDE.md - Claude Code / T3 Code 规则导航适配器

> 适用工具：Claude Code（含 T3 Code harness）
> 定位：与 `AGENTS.md` 等价的纯导航适配器（Qoder 侧入口为 `AGENTS.md`）
> 规则正文唯一事实源：`.qoder/rules/`（中央库同步区，**禁止本地修改**，改规则去中央库改）
> 创建：2026-12-15

---

## Always Apply（每轮自动生效）

@.qoder/rules/core-identity.md
@.qoder/rules/core-red-lines.md

> 若当前 harness 未解析 `@` 导入：会话启动时先 Read 上述两个文件。

## 按需规则（命中触发条件时 Read 对应文件）

| 规则文件 | 触发场景 | Qoder 类型 |
|---------|---------|-----------|
| `.qoder/rules/work-management.md` | 任务启动 / Plan Mode / 范围控制 / 失败升级 | model-decision |
| `.qoder/rules/ai-behavior.md` | 编码 / 调试 / 重构 | model-decision |
| `.qoder/rules/agent-collaboration.md` | Subagent / Skill / Hook / MCP | model-decision |
| `.qoder/rules/context-management.md` | 长会话（>30 轮）/ 上下文压缩后 | model-decision |
| `.qoder/rules/design-document-management.md` | `design/doing/` 子文档生成 / 迭代 / 合并归档 | model-decision |
| `.qoder/rules/code-engineering.md` | 编辑源代码文件（*.ts/tsx/js/jsx/py/java/go/...） | specific |
| `.qoder/rules/code-finance-precision.md` | 金额计算相关代码（java/go/py） | specific |
| `.qoder/rules/design-persistence.md` | 新项目 / Plan Mode / 设计讨论 / BEACON | manual |
| `.qoder/rules/systematic-debug.md` | 任何 bug / test failure / 异常行为 | manual |
| `.qoder/rules/tdd-workflow.md` | 实现新功能 / bug fix | manual |
| `.qoder/rules/ears-spec.md` | 编写验收标准 / 测试用例 | manual |
| `.qoder/rules/verification-checklist.md` | 交付前自检 / commit / PR 前 | manual |
| `.qoder/rules/macos-path.md` | macOS 文件路径 / symlink 陷阱 | manual |
| `.qoder/rules/think-deep.md` | /tp /tt /ttt /tttt 深度思考 | manual |
| `.qoder/rules/framework-integration.md` | 外部框架协作（GSD/Superpowers/atdo） | manual |

## 项目关键指针

- 目录结构约定（单一事实源）：`STRUCTURE.md`
- 设计决策与当前状态：`design/BEACON.md`；任务跟踪：`design/TASK-TRACKER.md`；设计总览：`design/DESIGN-OVERVIEW.md`
- 设计文档与代码一致（底线）：改代码必同步 `design/*.md`，改文档必核对代码（见 `core-red-lines.md` §4.5）
- 同步区边界：`AGENTS.md`、`.qoder/rules/` 禁止写入项目特有内容（见 `STRUCTURE.md` §3）；本文件为项目自留区
- 大文档读取纪律：`design/*.md` 单文件 >50KB 禁止全量 Read，按头部索引分段读

---

_导航适配器 v1.0（2026-12-15）- 规则正文见 `.qoder/rules/`_
