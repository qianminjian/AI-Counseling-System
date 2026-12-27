# ToC 验证码一次性原子消费修复（2026-12-27，DOC-168 / TOC-UP-033）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」；审查 ToC 家庭账号验证码校验并发安全，最小修复后按隔离边界先红后绿验证。
> 范围：`TocAuthService.verifyCode` 及 `TocAuthServiceTest`；无 schema/API 路径/`.env`/密钥变更；未推送、未部署、未发布。

## 一、缺陷与证据（修复前）

- 代码事实：`TocAuthService.verifyCode` 先 `GET toccode:{phone}` 比较明文验证码，再执行 `redisTemplate.delete(codeKey)`；是否删除成功未被检查。
- 并发问题：
  1. 同一验证码被多个并发登录/注册请求同时读取并比较通过时，多个请求都可继续签发会话/创建账号（验证码重放）；仅靠后续处理无法阻止同一验证码并发消费。
  2. 成功路径无条件 `DEL codeKey` 还存在 TOCTOU：若在读取旧码与删除之间用户重新发送验证码生成新码，旧请求会误删新验证码。
- 影响：短信验证码一次性语义被破坏，增加账号接管/并发注册异常风险（ToC 登录注册核心链路）。
- 既有 `TocAuthServiceTest` 的 `delete` 默认返回 false（Mockito 默认值），旧实现忽略返回值，因此未暴露该问题。

## 二、修复内容

- `TocAuthService` 新增静态 Lua 脚本 `CONSUME_CODE_SCRIPT`：
  `if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end`
- `verifyCode` 比对通过后改为 `redisTemplate.execute(CONSUME_CODE_SCRIPT, List.of(codeKey), expected)` 原子 compare-and-delete：
  - 返回 `1L` 才视为消费成功，继续删除 attempts key；
  - 返回 `0L`/`null` 时抛业务错误「验证码错误或已过期」，不查询账号、不写库、不签发会话。
- 保留原有失败次数限制（5 次废码）、手机号脱敏与发送冷却逻辑不变。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-toc-rem-KfXJF3`）

- 隔离边界同 DOC-167（mktemp 新建、realpath 一致非符号链接、77 个符号链接全部内部 0 外指、缓存/临时目录重定向、`mvn -o` 离线、无联网安装、不触碰原树产物）。
- 红测（修复前）：`TocAuthServiceTest.verifyCodeConcurrentReplayRejected` 失败（模拟原子消费返回 `0L`，旧实现仍登录成功并继续调用 `accountMapper.selectOne`；修复前定向 4 类 65 tests / 4 failures）。
- 绿测（修复后）：
  - `TocAuthServiceTest` **18 passed**（新增并发重放用例 + 既有发送/冷却/错误/锁定/注册登录用例）。
  - 全量 6 模块 **2643 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**。
- 限制：本地为 Mockito 单测（未连接真实 Redis 执行 Lua）；Lua 脚本语法与真实 Redis 行为需在集成/CI 环境复核。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `backend/counseling-service/src/main/java/com/mindsafe/service/toc/TocAuthService.java` | 新增原子消费 Lua 脚本；成功路径改 compare-and-delete，失败不继续 |
| `backend/counseling-service/src/test/java/com/mindsafe/service/toc/TocAuthServiceTest.java` | setUp 默认 stub 原子消费返回 1；新增并发重放回归用例 |
| `reports/toc-auth-code-atomic-consume-2026-12-27.md` | 本报告 |
