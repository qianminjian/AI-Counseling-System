# 无屏终端恢复出厂清空 server_url 修复（2026-12-26，DOC-162 / TOC-UP-027）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」。隔离副本离线验证，不访问生产/真实数据，不安装依赖，不推送/部署/发布。

## 一、问题

`DeviceService.factoryReset` 设置 `deviceUpdate.setServerUrl(null)` 后调用 MyBatis-Plus `updateById`。默认 `updateStrategy=NOT_NULL` 会跳过 null 字段，恢复出厂实际**未清空 `server_url`**：设备状态回 `UNACTIVATED` 后仍残留旧配网服务器地址，再次配网/回连可能指向上一位用户的服务器地址，与「恢复出厂」语义不符。

## 二、修复

- `backend/counseling-domain/src/main/java/com/mindsafe/domain/mapper/DeviceMapper.java`：新增 `resetFactoryState(deviceId, status, updatedAt)`，显式 SQL `UPDATE tenant_template.device SET status = #{status}, server_url = NULL, updated_at = #{updatedAt} WHERE device_id = #{deviceId}`。
- `backend/counseling-service/src/main/java/com/mindsafe/service/device/DeviceService.java`：`factoryReset` 改调 `resetFactoryState`，不再使用 `updateById` 清空 null。
- 无 schema/API 路径变更；无 `.env`/密钥改动。

## 三、验证（隔离 mktemp 副本，离线）

- 红测：`DeviceServiceTest.factoryResetUnbindsAndResets` 更新断言（要求调用 `resetFactoryState` 且不再 `updateById`）修复前失败。
- 绿测：定向 `DeviceServiceTest` **27 passed**；后端全量 6 模块 **2639 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**（46+72+530+1376+603+12）。
- 隔离边界：副本 `/private/tmp/mindsafe-toc-rem-OQWD42`（`mktemp` 新建、realpath 一致、非符号链接），缓存重定向 + `mvn -o` 离线；副本内 3 个外部符号链接来自原树 `.ae-state/.ae-runtime/bin/python*`（未执行，删除仅移除副本内链接、目标仍存在）。清理前校验后删除并确认 **ABSENT**；原树构建产物未触碰。
- 说明：本项为设备域共享修复（toC 家庭终端与到校终端共用 `factoryReset`），需真实 PostgreSQL/集成环境复核 SQL（本轮为 Mockito 单测，无本地 DB）。
- 下一步：需负责人批准后推送触发 CI 并在 CI PostgreSQL 覆盖；本报告不构成正式商用发布批准。
