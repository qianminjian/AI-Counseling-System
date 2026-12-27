# ToC 真实 Redis 集成复核报告（2026-12-27，DOC-181 / TOC-INT-002）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」；补齐此前「本地无 Redis，TOC-UP-028/033 仅有 Mockito 单测」的验证缺口。
> 范围：新增 `backend/counseling-app/src/test/java/com/mindsafe/TocRedisIntegrationIT.java`（`*IT`，surefire 不跑、CI failsafe 运行）+ 报告/文档；未改生产代码/API/schema；未推送、未部署、未发布。

## 一、验证环境（隔离、不触碰生产数据）

- 本机：无 `redis-server`，使用原有远程服务器已有 `redis:7-alpine` 镜像启动**临时隔离容器**（唯一名称 `mindsafe-it-redis-…`，仅绑定服务器 `127.0.0.1:随机端口 33373`，无持久卷、无业务数据、默认无密码；未拉取镜像），通过 `ssh -L 127.0.0.1:52239:127.0.0.1:33373` 临时隧道供本机测试连接。
- 本机数据库：隔离副本 `/private/tmp/mindsafe-redis-OUt7UU` 内 PostgreSQL 15.17（数据/socket/日志均在副本内，随机端口 52227，48/50 迁移跳过 pgvector 的 V24/V30；Spring Boot 以 `CI_DB_URL` 外置模式启动，Flyway 关闭）；`mvn -o` 离线（克隆 `~/.m2` 到副本内）。
- 清理：测试后关闭 SSH 隧道（控制 socket exit，端口无监听）、删除远程临时 Redis 容器、停止本地 PostgreSQL（`pg_isready` 确认）、删除隔离副本确认 **ABSENT**；原树产物未触碰。

## 二、测试与结果

新增 `TocRedisIntegrationIT`（继承 `AbstractIntegrationTest`，自动使用 CI/外置 Redis 环境；真实 `StringRedisTemplate` + 真实 `TocAuthService`，仅 mock 账号库/短信/加密服务）：

| 用例 | 覆盖 | 真实 Redis 断言 |
|---|---|---|
| `sendCodeCooldownReserveAndReleaseOnRealRedis` | TOC-UP-028 | 短信发送失败时冷却键被释放（`hasKey=false`）；随后重试成功写入 code+cooldown，冷却 TTL 在 1-60s；立即二次发送被「60 秒」拒绝且不再触发短信；成功发送后短信调用 1 次 |
| `verifyCodeConcurrentReplayOnlyOnceOnRealRedis` | TOC-UP-033 | 两个线程同时用同一验证码登录：**恰好 1 成功 / 1 `BizException`**；成功后 `toccode:{phone}` 与 `:attempts` 键均被删除（Lua compare-and-delete 原子消费生效，无并发重放） |
| `sendCodeConcurrentOnlyOneSmsOnRealRedis` | TOC-UP-028 | 两个线程并发发送验证码：恰好 1 成功 / 1 被冷却拒绝；短信服务仅被调用 **1 次**（SETNX 原子抢占生效） |

- 首次运行：3 tests，1 failure（测试断言在失败发送后未重置 mock 计数，属测试夹具问题；修正 `clearInvocations` 后通过）。
- 最终结果：**3 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**（真实 Redis 7 + 本地隔离 PG15）。
- 后端既有全量单测保持 **2650 tests，0 failures，0 errors，0 skipped**（本类为 `*IT`，不改变 surefire 计数）；CI 将在 `mvn verify` 中用 CI 服务 Redis 执行本类（本次本地提交未推送，CI 尚未运行）。

## 三、限制

- 本机无 Redis 二进制，验证使用远程服务器上临时隔离容器 + SSH 隧道；容器仅监听 127.0.0.1 随机端口且用后即删，未使用生产 Redis 数据/实例。
- 本次使用 mock 的 `SmsService`/账号库；真实短信通道仍未配置（`SMS_PROVIDER=logging`），真实短信送达/模板不在本轮范围。
- 验证覆盖真实 Redis Lua 脚本与 SETNX 行为；未修改 `TocAuthService.rateLimitCheck` 的 INCR+EXPIRE，也未做 Redis 故障降级压测。
- 未执行 CI（本地提交未推送）；CI 环境差异待推送后复核。

## 四、变更文件

| 文件 | 变更 |
|---|---|
| `backend/counseling-app/src/test/java/com/mindsafe/TocRedisIntegrationIT.java` | 新增真实 Redis 集成测试 3 例（TOC-INT-002） |
| `reports/toc-redis-integration-2026-12-27.md` | 本报告 |
| 文档 | 同步 CHANGELOG/BEACON/TASK-TRACKER/design/05 与 readiness 报告 |
