# ToC 档案更新并发删除零行守卫（2026-12-27，DOC-169 / TOC-UP-034）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」；审查 ToC 档案更新与并发删除交互，最小修复后按隔离边界先红后绿验证。
> 范围：`TocFamilyService.updateProfile` 及 `TocFamilyServiceTest`；无 schema/API 路径/`.env`/密钥变更；未推送、未部署、未发布。

## 一、缺陷与证据（修复前）

- 代码事实：`TocFamilyService.updateProfile` 先 `requireOwned` 读取档案，校验并修改内存对象，再调用 `profileMapper.updateProfileFields(...)`（显式 SET，WHERE 带 profileId + familyAccountId），随后无条件调用 `identityService.ensureForProfile(profile)`。
- 并发问题：若读取后档案被另一请求删除（`deleteProfile` 先擦除影子用户/同意记录再删档案，或隐私全量删除），`updateProfileFields` 的 UPDATE 影响 0 行；旧代码忽略返回值，仍将内存档案交给 `ensureForProfile`，可能为已删除档案重新创建影子 users 记录与监护人同意记录（孤儿身份/隐私删除后数据残留）。
- 既有 `TocFamilyServiceTest` 未 stub `updateProfileFields` 返回值（默认 0），旧实现忽略返回值所以测试通过，暴露测试缺口。

## 二、修复内容

- `TocFamilyService.updateProfile` 接收 `updateProfileFields` 返回的受影响行数；`updated == 0` 时抛 `BizException(ErrorCode.RESOURCE_NOT_FOUND, "档案不存在或已删除")`，不调用 `identityService.ensureForProfile`。
- 正常更新（1 行）行为不变；`updateProfileFields` 的显式 SET/归属条件不变。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-toc-rem-KfXJF3`）

- 隔离边界同 DOC-167（mktemp 新建、realpath 一致非符号链接、77 个符号链接全部内部 0 外指、缓存/临时目录重定向、`mvn -o` 离线、无联网安装、不触碰原树产物）。
- 红测（修复前）：`TocFamilyServiceTest.updateConcurrentDeletedProfileRejected` 失败（stub 0 行时未抛异常、仍返回档案并调用 `ensureForProfile`）；修复前定向 4 类 65 tests / 4 failures。
- 绿测（修复后）：
  - `TocFamilyServiceTest` **12 passed**（含既有创建/更新清空/部分更新/跨账号拒绝/删除 + 新增 0 行守卫用例）。
  - 全量 6 模块 **2643 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**。
- 限制：仅覆盖「更新影响 0 行」的已提交并发删除路径；未在真实 PostgreSQL 上执行并发事务探测，也未能完全消除「更新事务提交前删除事务先擦除影子用户」的极窄交叉窗口（需行锁/集成测试另行验证），不宣称覆盖全部数据库级竞态。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `backend/counseling-service/src/main/java/com/mindsafe/service/toc/TocFamilyService.java` | 更新 0 行抛 RESOURCE_NOT_FOUND 并跳过影子身份同步 |
| `backend/counseling-service/src/test/java/com/mindsafe/service/toc/TocFamilyServiceTest.java` | setUp 默认 stub 更新返回 1；新增并发删除 0 行回归用例 |
| `reports/toc-profile-update-concurrent-delete-2026-12-27.md` | 本报告 |
