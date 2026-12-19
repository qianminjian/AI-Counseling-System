-- V50: toC 家庭版保留平台租户（doing/100 §4.1，DOC-129）
--
-- 背景：toC 家庭账号是平台级（tenantId=null），孩子档案不是 users 记录；
-- 复用现有对话引擎（ConversationService 全程 tenantId + studentUserId，且受租户行隔离
-- 拦截器与 GuardianConsentGate 约束）需要为 toC 对话建立归属模型：
--   虚拟平台租户 TOC + 孩子影子 users 记录（user_id = toc_child_profiles.profile_id，
--   tenant_id = TOC）+ 监护人同意记录（consent_records, tenant_id=TOC, user_id=profileId）。
-- 本迁移只插入保留租户种子行（无 schema 变更）；EntitlementFilter 依 tenants.status=active
-- 解析为 STANDARD（含 ai_chat / tts / voice_input），toC 设备对话接口才可通过权益校验。
-- 隔离不变量：所有 toC 家庭共用 TOC 租户，查询/写入必须同时按 tenant_id=TOC 与
-- student_user_id=profileId 过滤；禁止在 TOC 租户使用 1:N 声纹比对（跨家庭匹配风险）。

INSERT INTO public.tenants (tenant_id, tenant_code, tenant_name, status)
VALUES ('90000000-0000-0000-0000-0000000000c0', 'TOC', 'toC 家庭版（平台级）', 'active')
ON CONFLICT (tenant_code) DO NOTHING;
