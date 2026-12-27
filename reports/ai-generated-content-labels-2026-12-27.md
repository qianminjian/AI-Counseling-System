# AI 生成内容显式标识实施记录（2026-12-27，DOC-175 / COMP-AI-LABEL-001）

> 任务来源：负责人 2026-12-27 指令「法务口径与 AI 生成内容标识：你帮我全面实施……」。
> **边界声明**：AI 不能承担律师/法务角色，不能出具法律意见、签署合规结论或替负责人作监管判断（红线 #7）。本轮工程侧按保守方案完成四端 Web 的 AI 生成内容显式标识与技术验证，同时交付 `compliance/legal/` 法律文本草案/法务复核清单供执业律师审定；最终文案、位置、隐式/元数据标识及硬件终端标识由负责人/律师决策。

## 一、已实施标识（提交 `0f09e8ee`）

| 端 | 位置 | 文案 | 说明 |
|---|---|---|---|
| 学生端 H5 | `ChatRoomHeader.tsx`（聊天页顶部栏） | `AI 伙伴 · 内容由 AI 生成` | 对话全程持续可见 |
| 学生端 H5 | `MessageBubble.tsx`（仅 assistant 气泡） | `AI 生成` 徽标 | 用户/系统消息不显示 |
| 家长端 H5 | `toc-assessment/index.tsx`（成长观察页标题下） | `本页内容由 AI 生成，仅供家长参考` | 保留原非医疗诊断免责声明 |
| 教师端 Web | `SessionSummaryCard.tsx`（AI 摘要卡片，JSON/非 JSON 两分支） | `内容由 AI 生成，仅供教学参考` | 覆盖 AI 会话摘要 |
| 教师端 Web | `StudentPanel.tsx`（学生档案详情头部） | `画像与摘要由 AI 辅助生成，仅供教学参考` | 覆盖画像雷达/摘要入口 |

- 已有 AI 身份/非医疗告知保留：学生端登录页/首次同意门禁（`LoginPage.tsx`、`ConsentGate.tsx`）、家长端成长观察免责声明。
- 样式：家长端新增 `toc-assessment__ai-label`（弱化说明文字，不遮挡核心内容）。

## 二、测试与构建验证（隔离副本 `/private/tmp/mindsafe-impl-4Y9xZO`）

- 红测：学生端 2 failed（消息气泡/header 标识缺失）+ 家长端 1 failed + 教师端 3 failed（摘要卡片两分支、档案详情缺失）。
- 绿测：定向测试全部通过后全量：student-h5 **78 文件 978 tests**、parent-h5 **28 文件 285 tests**、teacher-web **35 文件 221 tests**，均 0 failed；admin-web 未改（64 tests 沿用历史）。
- 四端构建（隔离副本）：admin-web 1.0M、student-h5 148M、teacher-web 1.8M、parent-h5 556K，均退出 0；已上传生产并校验 `index.html` md5 一致；生产 bundle 中确认包含标识文案（parent-h5 `chunk/587.js`、student-h5、teacher-web assets）。
- 四端前端合计 **1548 tests**（admin 64 / parent 285 / student 978 / teacher 221）。

## 三、未覆盖/待法务与后续

- 硬件终端固件显示（`firmware/esp32-terminal/main/board.c` 等）未改：按负责人指示硬件相关工作后续统一处理。
- 导出文件/复制内容/API 元数据/隐式标识未改：待律师确认适用规范后实施（见 `compliance/legal/ai-generated-content-labeling.md`）。
- 法律文本草案：`compliance/legal/privacy-policy-draft.md`、`user-agreement-draft.md`、`children-personal-info-notice-draft.md`、`legal-review-brief.md`（均待律师审定）。
- 合规结论/对外发布/监管报送须由负责人与执业律师完成；本记录不构成合规批准。
