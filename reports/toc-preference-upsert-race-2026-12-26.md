# toC 设备偏好并发首次保存唯一约束冲突修复（2026-12-26，DOC-160 / TOC-UP-025）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」。本轮在隔离副本离线验证，不访问生产/真实数据，不安装依赖，不推送/部署/发布。

## 一、问题

`DevicePreferenceService.setPreferences` 采用「先 `selectOne` 判断不存在 → `insert`」的 upsert。V43 表存在唯一约束 `uk_device_prefs_family (device_code, family_account_id)`：并发首次保存（多端/重试）时两个请求都可能查到 null 并同时 insert，后者触发 `DuplicateKeyException` 返回 500，且可能以默认草稿覆盖用户已保存偏好。

## 二、修复

- `backend/counseling-service/src/main/java/com/mindsafe/service/device/DevicePreferenceService.java`：`insert` 捕获 `DuplicateKeyException` 后按 `(family_account_id, device_code)` 回查并发创建行；查到则以显式 `updatePreferenceFields` 写入本次值（保留 TOC-UP-021 允许清空 null 语义），查不到则原样抛出。
- 无 schema/API 路径变更；无 `.env`/密钥改动。

## 三、验证（隔离 mktemp 副本，离线）

- 红测：`DevicePreferenceServiceTest.setRecoversFromConcurrentInsert` 在修复前以 `DuplicateKeyException` 报错失败（定向运行确认 FAIL）。
- 绿测：定向 `DevicePreferenceServiceTest` **10 passed**；后端全量 6 模块 **2639 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**（46+72+530+1376+603+12）。
- 隔离边界：副本 `/private/tmp/mindsafe-toc-rem-OQWD42`（`mktemp` 新建、realpath 一致、非符号链接），`cp -cR` 本机已缓存 `node_modules`/`~/.m2/repository`，重定向 `HOME/TMPDIR/XDG_CACHE_HOME/npm_config_cache`，`mvn -o` 离线执行；副本内 3 个外部符号链接来自原树 `.ae-state/.ae-runtime/bin/python*`（只读 uv 解释器，未执行，删除仅移除副本内链接、目标仍存在）。清理前校验后删除，确认 **ABSENT**；原树源码之外的构建产物/`dist`/`coverage` 未触碰。
- 下一步：需负责人批准后推送触发 CI；本报告不构成正式商用发布批准。
