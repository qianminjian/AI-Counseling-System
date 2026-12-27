# 合规与备案交付件索引（2026-12-27，DOC-177 / COMP-DELIV-001）

> **重要声明**：本目录文件由工程/产品侧根据现有系统事实整理，属于**草案与准备材料**，不是法律意见，不构成合规结论、监管申报文本定稿或对外承诺。AI 不能承担律师/法务角色，也不能替代负责人签署或提交备案；对外发布、提交备案或签署前须由具备资质的执业律师/法务及运营主体负责人审定并补全 `[待填]` 主体信息。
>
> 适用范围：MindSafe AI 小学生心理辅导系统（toB 校园版 + toC 家庭版「波波小伙伴」+ ESP32-S3 终端规划）。当前生产/远程环境状态见 `reports/production-release-ops-2026-12-27.md` 与 `reports/commercial-readiness-2026-12-26.md`。

## 一、交付件清单

| 类别 | 文件 | 用途 / 状态 |
|------|------|-------------|
| 法律草案 | `legal/privacy-policy-draft.md` | 隐私政策草案（toB/toC 通用+分述；待法务审定） |
| 法律草案 | `legal/user-agreement-draft.md` | 用户服务协议草案（含 AI 非诊断/监护人同意；待法务审定） |
| 法律草案 | `legal/children-personal-info-notice-draft.md` | 儿童/未成年人个人信息保护规则与监护人告知要点（待法务审定） |
| 法律草案 | `legal/legal-review-brief.md` | 法务复核问题清单与需决事项（红线 #7；负责人/律师决策） |
| AI 标识 | `legal/ai-generated-content-labeling.md` | AI 生成内容标识技术落地记录、建议文案/位置、元数据与缺口 |
| 算法备案 | `filings/algorithm-filing-materials.md` | 算法备案/生成式 AI 接入登记材料底稿与安全自评估要点（待主体确认后提交） |
| 教育 App 备案 | `filings/education-app-filing-checklist.md` | 教育移动应用备案材料清单与依赖顺序 |
| ICP 备案 | `filings/icp-filing-checklist.md` | 网站/App ICP 备案前置材料清单 |
| 等保二级 | `security/mlps-level2-readiness-checklist.md` | 等保二级技术证据索引、差距与测评前需补文档/流程 |
| 企业主体 | `entity/entity-registration-checklist.md` | 企业主体注册与资质前置清单 |

## 二、已由工程侧完成的技术配套（供法务/备案引用）

- 生产已启用字段加密（AES-256-GCM）：`ENCRYPTION_ENABLED=true`，密钥版本 1，存量回填完成（2026-12-27），详见 `reports/production-release-ops-2026-12-27.md`。
- 已补全 `/parent/` 等前端路由与 `/api/` 安全响应头（HSTS/CSP/X-Content-Type-Options/X-Frame-Options/Referrer-Policy/Permissions-Policy），全量四端路由已上线。
- AI 生成内容显式标识（学生端聊天 header/消息气泡、家长端成长观察、教师端摘要与档案）已实现，详见 `compliance/legal/ai-generated-content-labeling.md` 与提交 `0f09e8ee`。
- 数据安全与删除：字段加密、隐私删除（TocDataEraser）、RBAC/租户隔离、审计日志、备份与恢复演练已有代码/记录；等保证据索引见 `security/mlps-level2-readiness-checklist.md`。

- 异机加密备份与定期恢复演练：2026-12-27 已实施（OPS-BACKUP-001 / DOC-178，`reports/offsite-encrypted-backup-2026-12-27.md`），含 DB dump 与 `ENCRYPTION_*` 密钥配置异机加密、每日/每月 launchd 与恢复演练。

## 三、仍需负责人/律师/外部机构完成（AI 不能代办或决策）

1. 填写并审定全部法律文本中的主体信息、联系方式、生效日期、业务范围与免责/责任限制表述（律师意见书）。
2. 企业主体注册、对公账户/域名实名、ICP 备案（见 `entity/`、`filings/icp-filing-checklist.md`）。
3. 等保二级定级备案与测评机构测评（见 `security/mlps-level2-readiness-checklist.md`）。
4. 生成式 AI 算法备案/接入登记材料核对与提交（见 `filings/algorithm-filing-materials.md`；最终适用路径以网信部门口径为准）。
5. 教育移动应用备案（依赖 ICP、等保、隐私政策、学校合作材料，见 `filings/education-app-filing-checklist.md`）。
6. 真实 SMS 凭证/模板、法务对外口径定稿与年度合规审计（上线后 1 年内）。
