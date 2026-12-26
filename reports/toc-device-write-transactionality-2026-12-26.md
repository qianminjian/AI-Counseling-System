# 设备解绑/恢复出厂多写事务原子性补齐（2026-12-26，DOC-166 / TOC-UP-031）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」。隔离副本离线验证，不访问生产/真实数据，不安装依赖，不推送/部署/发布。

## 一、问题

- `DeviceService.unbind` 依次更新全部绑定、设备状态、写操作审计；`factoryReset` 依次更新全部绑定、写审计、设备状态。两方法此前均未声明 `@Transactional`，中途 DB 异常会留下「部分绑定仍 ACTIVE」或「绑定已解但状态未回未激活」等不一致中间态。
- `TocDeviceService.unbind` 先调用 `deviceService.unbind`，再清理该家庭在该设备上的偏好（防跨家庭泄漏/隐私残留）。方法未声明 `@Transactional`，偏好删除失败时设备已解绑但偏好仍残留，且接口返回错误、前端无明确恢复语义。

## 二、修复

- `backend/counseling-service/src/main/java/com/mindsafe/service/device/DeviceService.java`：`unbind`、`factoryReset` 增加 `@Transactional`。
- `backend/counseling-service/src/main/java/com/mindsafe/service/toc/TocDeviceService.java`：`unbind` 增加 `@Transactional`，使「归属校验 + 解绑 + 偏好清理」处于同一事务（与 `TocPrivacyService.deleteAllData` 外层事务亦兼容加入）。
- 新增反射单测锁定注解契约（沿用项目既有 `@Transactional` 守护断言模式）：`DeviceServiceTest.deviceWritesAreTransactional`、`TocDeviceServiceTest.unbindIsTransactional`。
- 无 schema/API 路径变更；无 `.env`/密钥改动。

## 三、验证（隔离 mktemp 副本，离线）

- 红测：新增 2 个事务注解断言 + `factoryResetUnbindsAndResets` 修复前失败（共 3 failures）。
- 绿测：定向 `DeviceServiceTest` 27 + `TocDeviceServiceTest` 6 等 5 类 **71 passed**；后端全量 6 模块 **2639 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**（46+72+530+1376+603+12）。
- 隔离边界：副本 `/private/tmp/mindsafe-toc-rem-OQWD42`（`mktemp` 新建、realpath 一致、非符号链接），缓存重定向 + `mvn -o` 离线；副本内 3 个外部符号链接来自原树 `.ae-state/.ae-runtime/bin/python*`（未执行，删除仅移除副本内链接、目标仍存在）。清理前校验后删除并确认 **ABSENT**；原树构建产物未触碰。
- 说明：事务行为依赖 Spring 代理，本轮为 Mockito 单测 + 注解断言，无本地 PostgreSQL 真实回滚演练，需 CI/集成环境补验。
- 下一步：需负责人批准后推送触发 CI；本报告不构成正式商用发布批准。
