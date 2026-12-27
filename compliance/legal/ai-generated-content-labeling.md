# AI 生成内容标识技术落地与建议方案（2026-12-27，DOC-175 / COMP-AI-LABEL-001）

> **草案性质**：技术实现记录 + 标识方案建议，供负责人/法务审阅；不构成法律意见或监管合规结论。最终文案、显著性、元数据/隐式标识适用范围须由执业律师/法务结合适用法规与业务形态确认（红线 #7）。

## 一、已实施的技术标识（2026-12-27，提交 `0f09e8ee`）

| 端/位置 | 文件 | 展示内容 | 说明 |
|---|---|---|---|
| 学生端聊天页顶部栏 | `frontend/student-h5/src/components/ChatRoomHeader.tsx` | `AI 伙伴 · 内容由 AI 生成` | 进入对话后持续可见，与登录/同意页既有 AI 身份告知形成连续提示 |
| 学生端 AI 消息气泡 | `frontend/student-h5/src/components/MessageBubble.tsx` | 气泡内 `AI 生成` 徽标（仅 assistant 消息） | 用户消息、系统消息不显示，避免误标 |
| 家长端成长观察页 | `frontend/parent-h5/src/pages/toc-assessment/index.tsx` | `本页内容由 AI 生成，仅供家长参考` | 保留原 `免责声明`（非医疗诊断、不能替代专业评估） |
| 教师端会话 AI 摘要卡片 | `frontend/teacher-web/src/components/teacher/SessionSummaryCard.tsx` | `内容由 AI 生成，仅供教学参考` | 覆盖结构化 JSON 摘要与非 JSON 原文摘要 |
| 教师端学生档案（画像/摘要入口） | `frontend/teacher-web/src/components/teacher/StudentPanel.tsx` | `画像与摘要由 AI 辅助生成，仅供教学参考` | 与原有雷达图/对话摘要入口同时展示 |
| 已有告知（复核保留） | `frontend/student-h5/src/components/LoginPage.tsx`、`ConsentGate.tsx` | “AI 情绪陪伴助手”“非医疗服务、非专业心理咨询” | 登录/首次同意前身份与边界告知 |

- 测试：学生端 `MessageBubble.test.tsx`/`ChatRoom.test.tsx`、家长端 `TocAssessmentPage.test.tsx`、教师端 `SessionSummaryCard.test.tsx`/`StudentPanel.test.tsx` 均新增断言并在隔离副本通过；学生端 78 文件 978 测试、家长端 28 文件 285 测试、教师端 35 文件 221 测试通过（2026-12-27 本地验证）。
- 未改动硬件固件显示（按负责人“硬件相关工作后续统一处理”），未改动导出 PDF/复制内容/API 元数据字段（见 §三）。

## 二、建议文案与显著性（待法务确认）

- 建议保留当前短句“内容由 AI 生成 / AI 生成 / 仅供…参考”，避免将 AI 内容描述为医疗诊断、治疗或专业心理评估。
- 建议在首次同意/隐私政策中解释：服务由 AI 模型生成回复与摘要，可能存在不准确或不完整；涉及安全风险时系统按安全优先策略转介可信成人与专业支持。
- 若法务认为需要在每条 AI 消息前/后添加更醒目文字或标识图形，可在现有 `MessageBubble` 徽标基础上升级，不影响后端接口。

## 三、尚未覆盖/待确认项

1. **硬件终端固件显示**（`firmware/esp32-terminal/main/board.c` 等）：当前仍为“波波小伙伴/波波”拟人化展示，无 AI 标识；按负责人安排留待硬件批次统一处理（需与 UI/硬件联调验证）。
2. **导出/复制内容与隐式元数据**：如后续提供 PDF/文本导出或分享，建议在导出文件页眉/页脚及文件元数据中增加“AI 生成”标识；当前未实现，需产品/法务确认规范后实施。
3. **模型调用留痕/日志**：后端已有 `model_call_logs`、`risk_events.review_json` 等留痕（见代码与设计）；是否需在响应元数据中附加生成标识字段（如 `aiGenerated: true`）需法务确认，当前未改 API 响应形状。
4. **监管适用性**：AI 标识具体条款适用、是否需备案/安全评估与标识方式，以网信/教育主管部门及律师意见为准。

## 四、验证与复核方式

- 本地验证：`student-h5`、`parent-h5`、`teacher-web` 构建与测试已在隔离副本执行；生产前端已重新构建上传并校验 `index.html` md5 一致。
- 线上抽查：学生端聊天页、家长端成长观察页、教师端会话摘要/档案页应显示上述文字；若法务调整文案需同步更新测试断言并重新构建四端前端。
