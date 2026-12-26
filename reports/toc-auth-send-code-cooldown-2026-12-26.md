# toC 验证码发送原子冷却键修复（2026-12-26，DOC-163 / TOC-UP-028）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」。隔离副本离线验证，不访问生产/真实数据，不安装依赖，不推送/部署/发布。

## 一、问题

`TocAuthService.sendCode` 先 `get` 冷却键再发送短信、最后 `set` 冷却键：两个并发请求可同时读到无冷却键，均调用 `SmsService.sendVerificationCode` 发短信并各生成验证码，后写入覆盖前者，导致重复短信成本、验证码失效与用户体验问题；并发窗口内 60s 重发限制形同虚设。

## 二、修复

- `backend/counseling-service/src/main/java/com/mindsafe/service/toc/TocAuthService.java`：
  - 使用 Redis `setIfAbsent(cooldownKey, timestamp, 60s)` 原子抢占；返回 false 即拒绝「发送过于频繁，请 60 秒后再试」，不调用短信。
  - 短信发送失败、短信异常或 Redis 写入验证码异常时释放已抢占的冷却键（`releaseCooldown`，best-effort，失败记录 warn 日志，不掩盖原始错误）。
  - 成功时保持 5 分钟验证码 TTL、失败次数重置、logging 回显策略与速率限制语义不变。
- 无 schema/API 路径变更；无 `.env`/密钥改动。

## 三、验证（隔离 mktemp 副本，离线）

- 红测：`TocAuthServiceTest` 修复前 3 failures（更新后的冷却用例、并发重复发送用例、短信失败释放冷却键断言）。
- 绿测：定向 `TocAuthServiceTest` **17 passed**；后端全量 6 模块 **2639 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**（46+72+530+1376+603+12）。
- 隔离边界：副本 `/private/tmp/mindsafe-toc-rem-OQWD42`（`mktemp` 新建、realpath 一致、非符号链接），缓存重定向 + `mvn -o` 离线；副本内 3 个外部符号链接来自原树 `.ae-state/.ae-runtime/bin/python*`（未执行，删除仅移除副本内链接、目标仍存在）。清理前校验后删除并确认 **ABSENT**；原树构建产物未触碰。
- 下一步：需负责人批准后推送触发 CI；真实 Redis/短信环境行为仍需集成验证；本报告不构成正式商用发布批准。
