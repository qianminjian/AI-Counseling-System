# toC 启用字段加密后手机号等值检索修复（2026-12-27，DOC-184 / TOC-UP-044）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」；审查 COMP-008 字段加密启用后的 toC 登录/注册链路，发现并修复随机 IV 加密导致手机号等值检索失效的 P0 缺陷，按隔离边界先红后绿并用真实 PostgreSQL 复核。
> 范围：`FieldEncryptionService`、`EncryptedFieldRegistry`、`EncryptionBackfillService`、`TocAuthService` 及对应单测/IT；**无 schema 迁移/API 路径/`.env`/密钥变更**；修复阶段未推送/部署（2026-12-27 负责人批准后已推送并部署生产，见 DOC-186 `reports/production-deploy-toc-fixes-2026-12-27.md`）。

## 一、缺陷与证据（修复前）

- **触发条件**：生产已于 2026-12-27 按负责人批准启用 `ENCRYPTION_ENABLED=true`（OPS-REL-001/DOC-176），加密字段含 `toc_family_accounts.phone`。
- **代码事实**：`FieldEncryptionService` 使用 AES-256-GCM + 每次随机 IV（`SECURE_RANDOM.nextBytes(iv)`），同一明文每次 `encrypt()` 产生不同密文；而 `TocAuthService`：
  - `register`：`encrypt(phone)` 后 `selectOne(phone = encrypted)` 做重复手机号预检并插入该密文；
  - `login`：`selectOne(phone = encrypt(phone))` 按新随机密文查询已入库密文。
- **实际影响（启用加密后）**：
  1. **登录永远查不到账号**：同一手机号每次加密结果不同，`phone = encrypt(phone)` 与库内密文不相等 → 合法账号登录返回「账号不存在，请先注册」；
  2. **重复注册绕过唯一性**：`register` 预检同样查不到；`uk_toc_family_phone UNIQUE(phone)` 约束的是密文列，而两次加密的密文不同 → 同一手机号可插入多条账号记录；
  3. **既有测试未覆盖真实启用语义**：`TocAuthServiceTest`/`TocRedisIntegrationIT` 均 mock `FieldEncryptionService` 为透传（`encrypt` 返回原值），`EncryptionBackfillServiceTest` 只断言密文以 `v1:` 开头；`toc-device-sim.py` 仅注册新账号（未用新账号再次登录），因此 UAT PASS=64 未暴露该缺陷。
- 结论：`ENCRYPTION_ENABLED=true` 环境下 toC 注册/登录不可用（正式商用阻断级）；修复前仅在本地确认，未触碰远程环境。

## 二、修复内容

1. **`FieldEncryptionService` 新增确定性加密格式（可等值检索）**
   - `encryptDeterministic(plaintext)`：输出 `v{version}d:<base64(iv+ciphertext+tag)>`；IV = HMAC-SHA256(密钥, 域分隔前缀 `mindsafe:field-encryption:deterministic-iv:v1:` ‖ 明文) 前 12 字节，同一密钥版本 + 同一明文恒得相同密文，不同明文 IV 伪随机独立；null/空白与加密未启用时保持透传语义，异常 fail-fast 拒绝明文降级。
   - `decrypt` 同时兼容原有随机密文 `v{version}:` 与确定性密文 `v{version}d:`（IV 随密文存储，解密路径一致）。
   - 新增 `isDeterministicEncrypted`、`isDecryptFailure`；`reEncrypt` 对确定性密文保持确定性（密钥轮换后仍可等值检索），随机字段保持随机。
   - `encrypt` 随机 IV 行为不变（`message_summaries`/`counseling_sessions`/`teacher_notes` 仍随机加密）。
2. **`EncryptedFieldRegistry`**：`BackfillableField` 增加 `deterministic` 标记；仅 `toc_family_accounts.phone` 标记为 `true`（登录唯一检索键），其余 3 字段保持 `false`。
3. **`EncryptionBackfillService`**（启动回填，仍由 `ENCRYPTION_ENABLED=true` 条件装配）
   - 确定性字段：明文 → 确定性密文；历史随机 IV 密文（`v{n}:`，如启用初期或恢复旧备份中的手机号）→ 解密后归一化为当前版本确定性密文；旧版本确定性密文 → 当前版本；当前版本确定性密文与目标一致则跳过（幂等）；无法解密的旧密文保持原样并 WARN（不覆盖损坏数据）。
   - 随机字段：保持原逻辑（仅在 `isEncrypted=false` 时加密，已加密跳过）。
4. **`TocAuthService`**：`register`/`login` 改用 `encryptDeterministic(phone)` 完成重复预检与登录等值查询；`decrypt` 调用方（`TocAuthService.getById/decryptPhone`、`TocGuardianAlertService`、`TocPrivacyService`）无需改动即可兼容两种格式。
5. **无 schema 变更**：确定性密文（11 位手机号约 56 字符）仍在 V49 `VARCHAR(96)` 容量内；唯一约束 `uk_toc_family_phone` 对确定性密文恢复生效。

## 三、部署/兼容说明（待批准部署时注意）

- 生产库当前为 2026-12-27 换新后的干净库（toC 账号 0），部署本修复后启动回填预期处理 0 行（幂等）；若加密启用后到本修复部署前已产生随机 IV 的 `toc_family_accounts.phone` 行，或从旧备份恢复出随机/明文手机号行，启动回填会自动归一化为确定性密文（无需手工 SQL）。
- 若该窗口内已因预检失效产生同手机号多条账号，需人工核对清理（本修复不自动合并/删除账号，避免误删数据；本地无生产数据无法确认是否存在）。
- 密钥轮换：新版本启用后确定性密文版本变化，重启时回填将旧版本确定性密文归一化到当前版本，保持等值检索；轮换演练仍需负责人安排。
- 安全取舍：确定性加密泄露「密文相等性」（手机号本身即为唯一检索键，可接受）；未新增盲索引列以避免 schema 迁移。

## 四、测试与证据（隔离副本 `/private/tmp/mindsafe-local-eJuI4Y`，离线）

- 隔离边界：mktemp 新建、`pwd -P` 一致、非符号链接、0 外指符号链接（77 个符号链接全部指向副本内）；`~/.m2` 与 `node_modules` 以 APFS clone 复制到副本；`HOME/TMPDIR/XDG_CACHE_HOME/npm_config_cache/MAVEN_OPTS` 重定向；`mvn -o` 离线；原树 `target/dist/coverage` 未触碰。
- **红测（修复前，真实加密启用）**：`TocAuthServiceTest` **21 tests / 2 failures**：
  - `encryptionEnabled_registerAndLoginUseSearchableCipher`：注册写入随机密文，登录同手机号查询不到账号；
  - `encryptionEnabled_duplicateRegisterRejected`：同手机号二次注册未被预检命中（未抛「已注册」）。
- **绿测（修复后）**：
  - 定向 `TocAuthServiceTest` 21 + `FieldEncryptionServiceTest` 17 + `EncryptedFieldRegistryTest` 5 + `EncryptionBackfillServiceTest` 7 = **50 passed**；
  - 后端全量单测 **2661 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**（common 46 / domain 72 / ai 530 / service 1398 / api 603 / app 12）；
  - 真实 PostgreSQL 集成：`TocPostgresIntegrationIT` **7/7 passed**（新增用例在真实 PG15 下验证确定性密文可等值查询、可解密、重复手机号触发 `uk_toc_family_phone` 唯一约束 DuplicateKeyException；48/50 迁移跳过需 pgvector 的 V24/V30，`SPRING_FLYWAY_ENABLED=false`）；
  - 真实 Redis 集成：`TocRedisIntegrationIT` **4/4 passed**（更新加密 mock 为确定性透传；本地 PG15 + 远程服务器临时隔离 `redis:7-alpine` 容器（仅 127.0.0.1 随机端口）+ SSH 隧道，无生产数据，用后已删除容器/关闭隧道）；
  - 前端未改（此修复仅后端）；parent-h5 保持上一轮基线。
- 清理：SSH 隧道关闭、远程临时容器 `mindsafe-it-redis-*` 确认 NONE、本地 PG 停止（端口无监听/`pg_isready` 无响应）、隔离副本删除确认 **ABSENT**。

## 五、限制

- **已推送并部署生产**（OPS-REL-002 / DOC-186，2026-12-27）：CI run `52093967270` success（含新增 PG IT 7/7 与 Redis IT 4/4）；生产新镜像 `sha256:386b0e22` healthy，启动日志 `字段加密服务初始化: 已启用, activeKeyVersion=1`、回填 `total=0`；生产定向验证注册→登录返回 token→重复注册被拒（400/10002）PASS，库内手机号前缀 `v1d:`，合成测试账号已清理（计数 0）；详见 `reports/production-deploy-toc-fixes-2026-12-27.md`。
- 未做生产数据核查（无权限且未访问）；未验证密钥轮换全流程（仅单测 reEncrypt 保持确定性）。
- 确定性加密在单密钥版本内等值；跨密钥版本依赖启动回填归一化。

## 六、变更文件

| 文件 | 变更 |
|---|---|
| `backend/counseling-service/src/main/java/com/mindsafe/service/security/FieldEncryptionService.java` | 新增确定性加密 `encryptDeterministic`/`isDeterministicEncrypted`/`isDecryptFailure`；`decrypt` 兼容 `v{n}d:`；`reEncrypt` 保留确定性 |
| `backend/counseling-service/src/main/java/com/mindsafe/service/security/EncryptedFieldRegistry.java` | 加密字段注册表增加 deterministic 标记；仅 `toc_family_accounts.phone` 为确定性 |
| `backend/counseling-service/src/main/java/com/mindsafe/service/security/EncryptionBackfillService.java` | 确定性字段回填/历史随机密文归一化/幂等跳过/不可解密保持原样 |
| `backend/counseling-service/src/main/java/com/mindsafe/service/toc/TocAuthService.java` | `register`/`login` 使用 `encryptDeterministic(phone)` |
| `backend/counseling-service/src/test/java/com/mindsafe/service/toc/TocAuthServiceTest.java` | 新增启用加密下注册→登录/重复注册 2 例（红→绿） |
| `backend/counseling-service/src/test/java/com/mindsafe/service/security/FieldEncryptionServiceTest.java` | 新增确定性加密/共存/透传/轮换 5 例 |
| `backend/counseling-service/src/test/java/com/mindsafe/service/security/EncryptedFieldRegistryTest.java` | 新增确定性字段清单断言 |
| `backend/counseling-service/src/test/java/com/mindsafe/service/security/EncryptionBackfillServiceTest.java` | 断言手机号回填为确定性密文；新增历史随机密文归一化/幂等/不可解密跳过 2 例 |
| `backend/counseling-app/src/test/java/com/mindsafe/TocPostgresIntegrationIT.java` | 新增真实 PG 确定性手机号查询/解密/唯一约束用例（7/7） |
| `backend/counseling-app/src/test/java/com/mindsafe/TocRedisIntegrationIT.java` | 加密 mock 增加 `encryptDeterministic` 透传桩 |
| `reports/toc-phone-encryption-searchable-2026-12-27.md` | 本报告 |
