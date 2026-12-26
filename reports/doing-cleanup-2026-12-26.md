# design/doing 专题核对、doing/102 合并归档与阻塞报告（2026-12-26，DOC-149 / DOING-CLEANUP-001）

> 任务来源：负责人指令「/doing 下的处理中的专题，核对一下是否有已经完成的：1、已经完成的，请全面仔细的更新相关设计文档，然后归档该专题问题。2、尚需处理的内容的，持续实施，实施完毕后，按 1 的要求来做。3、无法实施的内容，保留不动，给出报告说明。4、然后将 2c 的方向，全面推进商用发布的目标。」
> 范围：核对 `design/doing/` 全部处理中专题；对技术范围已完成的 doing/102 执行最终态合并、归档与索引同步；对无法实施的 doing/100、doing/101 保留不动并报告阻塞；随后推进 toC 商用方向（见 DOC-150 报告）。本轮不访问生产/真实数据、未安装依赖、未推送/部署/发布。

## 一、design/doing 盘点与判定

| 专题 | 状态核对证据 | 判定 |
|------|--------------|------|
| `doing/102_toC儿童陪伴聊天助手_升级方案与SPEC.md` | 状态：Phase A + Phase B 服务端 + TOC-UP-007 发布就绪加固 + TOC-UP-008 家长端趋势/周报展示均已实施；TOC-UP-001~017 全部 ✅（TASK-TRACKER §三十九）；后端全量 2633 测试（2026-12-26 隔离基线）、parent-h5 28 文件 266 测试 + tsc/build 全绿、OpenAPI 快照 192 paths/139 schemas（TOC-UP-009）、远程 UAT 模拟器 PASS=64 FAIL=0（2026-12-20 历史记录，本轮未重跑）；102 自身范围（toC 服务端 + parent-h5 展示/交互）无未完成本地功能项 | **技术范围已完成 → 合并设计文档并归档** |
| `doing/100_终端对话版本_ESP32-S3硬件接入方案与SPEC.md` | 服务端契约与固件工程/方案已落地；固件 HW-001~007/010/011 已于 2026-12-20 完成并 ESP-IDF 5.4.5 首次编译通过、宿主单测 63 checks（本轮复跑通过）；**HW-008/009/012/013 真机验证与 E2E-01~13 未执行（本机无 ESP32-S3 板卡）**；`report/online` 首次注册信任边界（协议/固件设计）待审批、固件显式 mode UI/IPC 规格待定 | **尚无法实施（硬件/审批阻塞）→ 保留 design/doing/100 不动** |
| `doing/101_硬件终端_ESP32-S3_后续实施待办与执行手册.md` | HW-001~007/010/011 ✅（2026-12-20，DOC-134）、HW-008/009/012/013 待硬件/待真机；与 doing/100 同一硬件阻塞 | **尚无法实施（硬件阻塞）→ 保留 design/doing/101 不动** |

说明：
- `doing/102` 关联的外部发布门禁（真实阿里云短信凭证/专用模板、告知同意/家长预警/非诊断对外口径法务复核、`ENCRYPTION_ENABLED=false` 加密启用决策、硬件真机验证、`report/online` 信任边界、固件显式 mode 入口）不属于本专题已完成技术实现范围，均已在 `design/frozen/60`、`design/frozen/61`、`design/doing/100/101`、`design/TASK-TRACKER.md` 与 `reports/commercial-readiness-2026-12-26.md` 登记，归档 102 不降低上述门禁、不宣称商用就绪。
- `doing/100`/`doing/101` 未做任何内容修改（仅保留原地）；本轮报告记录其阻塞原因与解锁条件。

## 二、doing/102 合并归档执行记录（按 design-document-management 规则）

1. **文件归档**：`design/doing/102_toC儿童陪伴聊天助手_升级方案与SPEC.md` → `design/his/102_toC儿童陪伴聊天助手_升级方案与SPEC.md`（`git mv`）；归档文件顶部状态标记为「已合并归档（2026-12-26，DOC-149）」，保留原文溯源；`design/doing/` 现仅剩 `.gitkeep`、`doing/100`、`doing/101`。
2. **主设计文档最终态更新**（合并结果，不新增过程数据）：
   - `design/01_系统概述与产品功能说明.md`：§六 toC 能力与最终态归档说明（TOC_001 陪伴、成长观察 L0~L4/trends/周报、support_guidance/mode、分级预警、parent-h5 页与 TOC-UP-007~017 加固；外部门禁仍在后续文档跟踪）。
   - `design/02_系统数据库整体设计.md`：ToC 表结构按迁移修正（`toc_family_accounts.family_account_id/status`、`toc_child_profiles.family_account_id/interests/updated_at`、`device_preferences.pref_id/family_account_id/voice_persona/dialogue_pref`）；102 无新增表/列（V50 种子，V42/V43/V49 既有承载）。
   - `design/03_系统整体技术架构设计.md`：§4.1.1 TOC 分支（`PromptAssemblyService`/`TocAssessmentService`/`TocGuardianAlertService`/`AUX_TOC_001`/`TocSupportPolicy`/`TocDataEraser`/`TocAccountGuard` 等）引用改指 `his/102`。
   - `design/05_系统测试指导.md`：追加同步 DOC-149 合并归档最终回归基线（后端 2633、parent-h5 266、shell 17/17、voice 56+1skip）与 UAT 历史结果口径；`toC 成长观察/Phase B` 测试表来源改指 `his/102`。
   - `design/06_系统配置与外部服务依赖设计.md`：阿里云 SMS/预警模板/回显开关/设备签名配置条目来源改指 `his/102`（配置内容不变）。
   - `design/07_商业化实施合规专题方案.md`：§4.3 toC 合规追加条目来源改指 `his/102`（合规口径复核门禁保持不变）。
   - `design/08_系统功能概要设计.md`：§六 ToC 端点（dialogue/session、report/renew、config pull children、成长观察/周报、mode、档案/偏好校验）来源改指 `his/102`；补充归档最终态与 OpenAPI 快照 192 paths/139 schemas、档案可选字段显式 null 清空。
   - `design/09_学生端上卷·对话引擎与安全.md`：`TOC_001` 模板/SAF_002 儿童陪伴合规/`support_guidance`/`mode`/`AUX_TOC_001` 条目来源改指 `his/102`。
   - `design/10_学生端下卷·个性化与情感交互.md`：TOC 画像/观察合并（`toc_observations` ≤20）、评估聚合口径来源改指 `his/102`。
   - `design/12_家长端功能详细设计.md`：§5 标题/来源/验收与待办改指 `his/102`；追加 102 合并归档最终态说明（含 TOC-UP-010~017 最终态、parent-h5 266 测试）。
   - `design/13_领域词汇表.md`：TOC 租户/成长观察/非显性心理评估/AUX_TOC_001/support_guidance/session mode 等术语溯源改指 `his/102`。
3. **导航与索引同步**：
   - `design/DESIGN-OVERVIEW.md`：头部新增 2026-12-26 更新（DOC-149）；历史归档计数 103→104、doing 归档 52→53，加入 102；§2.3 doing/102 行改为「✅ 已合并归档（2026-12-26，DOC-149）→ 终态并入 01/02/03/05/06/07/08/09/10/12/13/15」；toC 定位摘要来源改指 his/102。
   - `STRUCTURE.md`：§2.2 doing 状态移除 102（注明已归档 his/102）、§2.15 firmware 引用改指 his/102、变更日志追加 2026-12-26 行。
   - `design/TASK-TRACKER.md`：新增 DOC-149 合并归档登记与 `DOING-CLEANUP-001` 行；§三十九标题/说明中的设计来源改指 `design/his/102_toC...`。
   - `design/BEACON.md`：头部更新块、设计演进日志、待办清单追加 DOC-149；toC 告知/预警/非诊断对外口径问答引用改指 `his/102 §2.3`。
   - `README.md`、`DEPLOY-GUIDE.md`、`doc/NST-HW-02_波波蛋_硬件落地实施方案.md`、`reports/commercial-readiness-2026-12-26.md`：活动引用 `doing/102` 统一改指 `his/102`；历史报告/CHANGELOG 中的旧路径保留作历史记录。
4. **合并后验证清单**：
   - `design/doing/` 保留 `.gitkeep`、`100_...`、`101_...`（102 已移出）。
   - `design/his/102_toC儿童陪伴聊天助手_升级方案与SPEC.md` 存在且带归档状态。
   - 主文档最终态描述与代码/测试基线一致（后端 2633、parent-h5 266、OpenAPI 192/139、UAT PASS=64 历史口径）。
   - `DESIGN-OVERVIEW.md`、`STRUCTURE.md`、`TASK-TRACKER.md`、`BEACON.md` 已同步。
   - 本轮无源码/API/schema 变更；未新增依赖；未推送/部署/发布。

## 三、无法实施专题阻塞报告（doing/100、doing/101）

| 阻塞项 | 证据/现状 | 解锁条件/下一步 | 归属 |
|--------|-----------|-----------------|------|
| HW-008 录音格式/通道确认（MIC1、16k/32bit/2ch） | `doing/101` 待办表 ⏳ 待硬件；`design/doing/100` §7.2/§7.3 E2E 验收；固件宿主单测 63 checks 通过 | 连接 ESP32-S3 板卡按 doing/100 §5.1/§7.3 验证并记录 | 硬件/项目负责人 |
| HW-009 播放链路确认（TTS MP3、PA 时序、切回录音） | 同上 | 板卡到位后真机验证 | 硬件 |
| HW-012 烧录 + E2E-01~13 真机联调（含 30 分钟/20 轮长稳） | 同上；本机无硬件串口设备（2026-12-20 记录） | 板卡/烧录环境 + 远程或隔离测试服务 | 硬件/测试 |
| HW-013 固件冻结与刷机 SOP 正式版 | `merged-binary.bin` 可构建（历史 0x710000 B），需 HW-012 真机通过后登记 SHA-256/版本 `td-0.1.0` | 完成真机验证后冻结 | 硬件 |
| `report/online` 首次免 token 自动注册信任边界 | `reports/toc-release-readiness-2026-12-20.md` 登记：协议/固件设计面（SN↔deviceCode 派生校验或配对证明增强）需设计审批 | 负责人审批协议方案后实施并回归；不得擅自改协议 | 项目负责人/架构 |
| 固件显式 mode 入口 UI/IPC 规格 | `doing/102` Phase B / `doing/100` P1 明确「显式 mode 入口随后续」；缺具体 UI/IPC 验收规格与硬件 | 产品/设计确认规格后在硬件联调阶段实施 | 产品/负责人 |

结论：doing/100、doing/101 均因**外部硬件（ESP32-S3 板卡）与设计审批条件未满足**无法在本机完成；按负责人要求**保留不动**，`design/doing/` 保留两文件，待板卡与审批到位后按 doing 流程继续实施并合并归档。已完成的 doing/102 已按流程合并归档。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `design/doing/102_toC儿童陪伴聊天助手_升级方案与SPEC.md` → `design/his/102_toC儿童陪伴聊天助手_升级方案与SPEC.md` | 归档并标记状态 |
| `design/01`、`02`、`03`、`05`、`06`、`07`、`08`、`09`、`10`、`12`、`13`、`DESIGN-OVERVIEW.md`、`STRUCTURE.md`、`TASK-TRACKER.md`、`BEACON.md`、`README.md`、`DEPLOY-GUIDE.md`、`doc/NST-HW-02_波波蛋_硬件落地实施方案.md`、`reports/commercial-readiness-2026-12-26.md` | 102 最终态/引用/归档索引同步与 ToC 表结构/测试基线修正 |
| `reports/doing-cleanup-2026-12-26.md` | 本报告 |
| `CHANGELOG.md` | 记录 DOC-149 合并归档与阻塞报告 |

## 五、未验证 / 限制

- doing/102 合并以既有实现、本轮隔离基线（后端 2633、parent-h5 266、shell 17/17、voice 56+1skip；UAT PASS=64 为 2026-12-20 历史记录未重跑）与代码/文档交叉核对为依据；未访问远程 UAT/生产，未重新部署。
- doing/100/101 仍需硬件与审批；本报告不替代真机验收。
