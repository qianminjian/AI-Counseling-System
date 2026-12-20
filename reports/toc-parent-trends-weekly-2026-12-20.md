# toC 家长端成长观察：趋势与周报展示（2026-12-20，DOC-136 / TOC-UP-008）

> 任务来源：`design/doing/102_toC儿童陪伴聊天助手_升级方案与SPEC.md` §3.4 / Phase B（parent-h5 接入新 trends/周报展示）；`design/TASK-TRACKER.md` TOC-UP-008。
> 范围：仅 `frontend/parent-h5`（成长观察页与 API 服务层/端点常量/测试/样式）；无后端改动、无 schema 变更、无远程部署/推送。

## 一、完成内容

| 文件 | 变更 |
|------|------|
| `frontend/parent-h5/src/services/endpoints.ts` | 新增端点常量 `tocAssessmentWeekly`（`GET /api/v1/toc/profiles/{profileId}/assessment/weekly`） |
| `frontend/parent-h5/src/services/toc.ts` | 扩展 `TocAssessment.trends`（4 周桶/30 天月报/周对比/observationCount）类型；新增 `TocAssessmentWeeklyReport`、`TocAssessmentInterestEvolution` 类型与 `getTocAssessmentWeekly(profileId)` |
| `frontend/parent-h5/src/pages/toc-assessment/index.tsx` | 并行加载成长观察（`/assessment`）与完整周报（`/assessment/weekly`）；新增「近 4 周变化」卡片（周对比方向、4 周每周等级/陪伴次数/对话轮次/负面占比/风险计数、近 30 天月报、成长观察条数）与「本周成长周报」卡片（报告周期、highlights、持续兴趣/新发现兴趣）；周报请求失败时局部降级提示，不阻塞基础成长观察 |
| `frontend/parent-h5/src/pages/toc-assessment/index.scss` | 补充趋势/周报/对比/周行/兴趣标签样式（复用青屿主题变量，L3/L4 提醒色） |
| `frontend/parent-h5/src/test/TocAssessmentPage.test.tsx` | 补齐趋势/周报/兴趣演变/月报展示断言与周报失败降级用例，并更新服务 mock |

## 二、验证结果

- 定向测试：`npx vitest run src/test/TocAssessmentPage.test.tsx src/test/apiContract.test.ts` → **38 tests passed**（端点契约测试确认新增 `tocAssessmentWeekly` 与消费面一致）。
- parent-h5 全量：`npm test` → **28 files / 236 tests passed**（原 233 + 新增 3 用例）。
- `npm run typecheck` → 通过（`tsc --noEmit` 无错误）。
- `npm run build` → 通过（webpack 编译成功，仅既有 entrypoint 体积警告）。
- 后端未修改，既有后端 2631 单测与远程 UAT 结果保持有效；本次未 push、未部署、未发布。

## 三、剩余阻塞与未实施任务（To C 端）

| 项 | 状态 | 说明 |
|----|------|------|
| 阿里云短信凭证/专用预警模板/法务口径 | ⛔ 待负责人/法务（红线 #7） | 影响真实验证码/家长预警短信；当前 `SMS_PROVIDER=logging` |
| `ENCRYPTION_ENABLED=false` | ⛔ 待负责人/合规决策（红线 #2/#3） | 商用前开启字段加密涉及配置与存量迁移评估 |
| 硬件终端真机验证 | ⛔ 待连接 ESP32-S3 硬件 | HW-008/009/012（录音/播放/E2E-01~13）；代码与首次编译已完成（DOC-134）；固件显式 `mode` 选择入口仍为 P1 |
| OpenAPI 快照刷新 | ✅ 已解决（2026-12-20，TOC-UP-009 / DOC-137） | `frontend/student-h5/src/__contract__/openapi.json` 已在隔离本机非生产环境重新生成（121/93 → 192/139 paths/schemas，+71/-0，补齐 ToC/设备/家长端点）；详见 `reports/openapi-snapshot-refresh-2026-12-20.md` |
| 远程备份卷 `deploy_dbbackups` 探测清理 | ⛔ 运维动作 | 需远程设置 `BACKUP_VOLUME=mindsafe_dbbackups` 或清理旧卷（涉及远程环境，本轮不部署/不改） |
| 设备首次上线信任边界 | ⚠️ 设计议题 | `report/online` 首注册无硬件证明；量产前建议评估 SN↔deviceCode 派生绑定/配对证明（涉及协议与固件，不擅自改设计） |
| 固件显式模式入口/OTA/唤醒等 P1 | ⚠️ 后续候选 | 属 doing/100 P1 候选与 doing/101 真机完成后迭代 |
