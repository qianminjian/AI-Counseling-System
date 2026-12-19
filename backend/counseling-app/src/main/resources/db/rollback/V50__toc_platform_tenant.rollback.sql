-- V50 rollback: toC 家庭版保留平台租户（doing/100 §4.1）
-- 安全回滚：仅当 TOC 租户下没有任何影子用户/对话数据时删除该保留租户行；
-- 存在数据时拒绝删除（保留租户行无副作用，由 TocDataEraser 清理数据后再回滚）。

DELETE FROM public.tenants
WHERE tenant_code = 'TOC'
  AND tenant_id = '90000000-0000-0000-0000-0000000000c0'
  AND NOT EXISTS (
      SELECT 1 FROM tenant_template.users
      WHERE tenant_id = '90000000-0000-0000-0000-0000000000c0'
  );
