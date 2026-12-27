# 校园家长端注册账号接管漏洞修复与并发唯一约束加固（2026-12-27，DOC-189 / TOC-048）

> 任务来源：负责人「请继续推进商用准备中可在本地完成的事项」（P1-5 持续本地代码审查修复）。审查 `ParentAuthService`（家庭码注册 / 手机号+密码登录）时发现已注册手机号追加绑定新孩子未校验原密码的账号接管缺陷，并同步处理并发注册/重复绑定的唯一约束 500 问题。
> 范围：`backend/counseling-service/src/main/java/com/mindsafe/service/auth/ParentAuthService.java`、`ParentAuthServiceTest.java`，新增 `backend/counseling-app/src/test/java/com/mindsafe/ParentAuthFlowIT.java`；**无 schema/API 路径变更**；修复阶段未推送/部署/发布（2026-12-27 负责人批准后已推送 `origin/main` 并部署生产 + 生产定向验证通过，见 DOC-190 `reports/production-deploy-parent-auth-2026-12-27.md`）。

## 一、缺陷与证据（修复前）

### 1.1 高危：已注册手机号追加绑定新孩子未校验原密码 → 既有家长账号可被接管

- 设计（design/12 §4.2）：家庭码注册支持同一家长「多孩」——同一手机号 + 家庭码可追加绑定第二个孩子。
- 实现（修复前 `ParentAuthService.doRegister`）：按「租户 + 手机号」查到既有 `ParentAccount` 后，只要该账号尚未绑定当前学生，就 `createLink(existing.parentId, student)` 并 `return existing`；**全程未校验请求中的密码**。`ParentAuthController.register` 随后直接为该 `existing` 账号签发 access/refresh token。
- 影响：攻击者只要知道**同租户任一有效家庭码** + **该租户某个已注册家长手机号**，即可用**任意 ≥6 位密码**调用 `/api/v1/parent/auth/register`，把自己的家庭码绑到既有家长账号并取得该账号 token → 可读取该家长名下所有绑定孩子的情绪周报/授权状态，并可撤回其授权。属认证绕过/越权（broken authentication）。
- **红测证据（单元）**：`ParentAuthServiceTest.existingAccountWrongPasswordRejected` → 修复前不抛异常（`Expected BizException to be thrown, but nothing was thrown`），即错误密码也能注册成功。

### 1.2 中危：并发注册 / 并发追加绑定撞唯一约束 → 500

- `parent_accounts.uq_parent_phone UNIQUE(tenant_id, phone)`（V16）与 `parent_student_links.uq_parent_student UNIQUE(parent_id, student_user_id)`（V16）存在，但 `doRegister` 未捕获 `DuplicateKeyException`：并发/重试注册新账号或并发追加同一孩子时直接抛出数据访问异常（兜底 500，而非业务错误）。
- **红测证据（单元）**：`concurrentDuplicateRegisterTranslatesDuplicateKey`、`concurrentDuplicateLinkTranslatesDuplicateKey` → 修复前抛 `DuplicateKeyException` 而非 `BizException`。

## 二、修复内容

1. **既有账号追加绑定前校验原密码**（`ParentAuthService.doRegister` 已有账号分支）：
   - `if (!passwordEncoder.matches(password, existing.getPasswordHash()))` → 抛 `BizException(PARAM_INVALID, "该手机号已注册，请输入原密码；如忘记密码请联系学校重置")`，不写关联、不签发 token。
   - 合法多孩家长使用原密码再次注册仍可追加绑定；错误密码无法取得既有账号 token。
2. **唯一约束冲突转业务错误**：
   - `parentAccountMapper.insert` 捕获 `DuplicateKeyException` → `BizException(PARAM_INVALID, "该手机号已注册，请直接登录或稍后重试")`；
   - 追加绑定/新建关联的 `createLink` 捕获 `DuplicateKeyException` → `BizException(PARAM_INVALID, "该手机号已绑定此学生，请直接登录")`。
   - 事务边界保持 `@Transactional`（捕获后抛 `BizException` 正常回滚，不继续在已中止事务内查询）。
3. **无 schema/API 变更**：接口路径、请求/响应形状不变（错误提示文案更新/新增业务错误）。

## 三、测试与证据

### 3.1 单元测试（隔离副本，离线 `mvn -o`）

- 红：`ParentAuthServiceTest` **13 tests / 3 failures**（见 §一）；
- 绿（修复后）：`ParentAuthServiceTest` **13/13 passed**；
  - 新增 3 例：原密码错误拒绝、并发注册撞唯一约束转业务错误、并发追加绑定撞唯一约束转业务错误；
  - 更新 2 个既有用例（`duplicateBindingRejected`、`existingAccountAppendsLink`）补充原密码匹配桩，以对齐新语义。
- 后端全量单测：**2664 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**（common 46 / domain 72 / ai 530 / service 1401 / api 603 / app 12；service 较上轮 +3）。

### 3.2 新增 HTTP + 真实 PostgreSQL 集成测试 `ParentAuthFlowIT`

`backend/counseling-app/src/test/java/com/mindsafe/ParentAuthFlowIT.java`（`*IT`，CI `mvn verify`/failsafe 自动执行）：

- 真实 PG 插入两个同租户学生（各带唯一 6 位家庭码）；
- ① 首次注册（家庭码 A + 手机号 + 密码）→ 200 `code=0`、返回 token 与 1 个孩子、`parent_accounts` 落库 1 行；
- ② 同手机号 + 家庭码 B + **错误密码** → **400 `code=10002`**、message 含「已注册」、`data` 为空；`parent_student_links` 仍为 1 行、`parent_accounts` 仍为 1 行；
- ③ 同手机号 + 家庭码 B + **原密码** → 200 `code=0`、返回**同一 parentId** 与 2 个孩子、关联 2 行；
- ④ 重复绑定同一孩子（原密码）→ 400 `code=10002`「已绑定此学生」，关联仍为 2 行（不落 500）。
- **负向对照**：仅在隔离副本临时移除原密码校验后重跑 → ② 失败 `expected: 400 BAD_REQUEST but was: 200 OK`（确认用例真实检出接管缺陷）；恢复修复后通过。
- 结果：`ParentAuthFlowIT` **1/1 passed**；与 `TocPostgresIntegrationIT`（7）+ `DataRetentionCleanupIT`（2）同库同批 **10/10 passed**。
- 隔离环境：`mktemp -d /private/tmp/mindsafe-parent-auth-an03hI`（已清理 ABSENT）；隔离 PG 15.17 随机端口 50611，48/50 迁移（跳过需 pgvector 的 V24/V30，V16 家长表包含在内）；`CI_DB_URL` 外置模式 + `SPRING_FLYWAY_ENABLED=false`；`~/.m2` APFS clone 到副本、`HOME`/`TMPDIR` 重定向、`mvn -o` 离线；原树 `backend/*/target` 未触碰。

## 四、限制与说明

- 本 IT 不调用登录接口（`LoginLockoutService` 依赖 Redis 锁定向，本地隔离 PG 模式无 Redis）；登录路径继续由既有单测与 CI Redis 服务覆盖。
- 观察到的既有设计限制（本轮未改，建议后续评估）：`ParentAuthService.doLogin` 按手机号跨租户 `LIMIT 1` 查账号——同一手机号在两个租户分别注册时登录命中不确定；家长注册锁定/验证码等未在本轮变更。
- 线上已初始化家长账号在本次修复后：多孩追加绑定需输入原密码（符合设计「原密码」预期）；如家长遗忘密码需学校重置（当前无自助找回密码流程，属后续功能/运营项）。
- `ParentAuthFlowIT` 依赖真实 PG 完整迁移（CI 为 PG16 + 全 50 迁移），推送后由 CI 自动复核。

## 五、变更文件

| 文件 | 变更 |
|---|---|
| `backend/counseling-service/src/main/java/com/mindsafe/service/auth/ParentAuthService.java` | 既有账号追加绑定前校验原密码；`DuplicateKeyException` 转业务错误 |
| `backend/counseling-service/src/test/java/com/mindsafe/service/auth/ParentAuthServiceTest.java` | 新增 3 例回归（红→绿）；更新 2 个既有用例桩 |
| `backend/counseling-app/src/test/java/com/mindsafe/ParentAuthFlowIT.java` | 新增家长注册 HTTP + 真实 PG 集成测试 |
| `reports/parent-register-password-takeover-2026-12-27.md` | 本报告 |
| `CHANGELOG.md`、`design/BEACON.md`、`design/TASK-TRACKER.md`、`design/05_系统测试指导.md`、`design/12_家长端功能详细设计.md`、`reports/commercial-readiness-2026-12-26.md`、`reports/toc-commercial-release-push-2026-12-26.md` | 同步 TOC-048 / DOC-189 记录 |
