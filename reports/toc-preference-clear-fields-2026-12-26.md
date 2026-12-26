# 后端 toC 设备偏好清空可选字段不持久化修复（2026-12-26，DOC-154 / TOC-UP-021）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」；继续核对 ToC 后端持久化边界，发现 `DevicePreferenceService` 与 TOC-UP-015 同类 MyBatis-Plus 更新跳过 null 缺陷并最小修复（先红后绿）。
> 范围：仅 `backend/counseling-domain/.../DevicePreferenceMapper.java`、`backend/counseling-service/.../DevicePreferenceService.java`、`backend/counseling-service/src/test/.../DevicePreferenceServiceTest.java`；无 schema/API 路径变更；未推送/未部署/未发布，未安装依赖，未访问生产/真实数据。

## 一、缺陷与证据（修复前）

- 规格/现状：`TocPreferenceController.set` 请求体 `{volume?, voicePersona?, dialoguePref?}`，缺省/空值解析为 null 传入 `DevicePreferenceService.setPreferences`；`device_preferences`（V43）三列均可空，NULL 表示未设置/设备默认；`setPreferences` 新建设备偏好时可直接写 null，但更新已有偏好时调用 `preferenceMapper.updateById(pref)`。
- MyBatis-Plus 全局未配置 `update-strategy`（默认 `NOT_NULL`），`DevicePreference` 无字段级更新策略注解，更新已有偏好时 `volume`/`voice_persona`/`dialogue_pref` 为 null 会被 SQL 跳过，导致清空可选偏好不持久化（与 TOC-UP-015 `TocChildProfile` 同类问题）。旧单测 `setUpdates` 只断言实体字段与 `updateById` 调用，未验证显式置 null 持久化。
- 属 ToC 后端偏好持久化正确性缺陷（无安全绕过）。

## 二、修复内容

- `DevicePreferenceMapper` 新增 `updatePreferenceFields(...)`：`@Update` 显式 SET `volume = #{volume}, voice_persona = #{voicePersona}, dialogue_pref = #{dialoguePref}, updated_at = #{updatedAt}`，WHERE 带 `pref_id`、`family_account_id`、`device_code` 归属条件防跨家庭误改；允许可选字段写入 null。
- `DevicePreferenceService.setPreferences` 更新分支改调 `updatePreferenceFields(...)`，不再使用默认跳过 null 的 `updateById`；新建分支不变。
- 单测更新/新增：`setUpdates` 断言显式更新方法收到 `dialoguePref = null` 且不再调用 `updateById`；新增 `setUpdatesClearsOptionalFields` 验证 voicePersona/dialoguePref 清空（null/空白归一为 null）与归属参数。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-toc-local-c7wQZO`）

- 本轮以 `mktemp -d /private/tmp/mindsafe-toc-local-XXXXXX` 新建隔离目录：复制 `parent-h5` 源码 + `shared` + `cp -cR` 克隆 `node_modules`、后端源码（排除 `target`/`.env*`/`__pycache__`）与 `~/.m2` 克隆、`/.npmrc`；核验 77 个符号链接全部指向隔离目录内（外指 0）；`HOME`/`XDG_*`/`TMPDIR`/`npm_config_*` 重定向并离线（`mvn -o`、`npm_config_offline=true`）；非 OS 级沙箱。
- 红测（修复前，后端全量 `mvn -o test`）：`MVN_RC=1`；`counseling-service` 模块 `Tests run: 1371, Failures: 2, Errors: 0, Skipped: 2`（`DevicePreferenceServiceTest.setUpdates`、`setUpdatesClearsOptionalFields` 因旧实现仍 `updateById` 失败）。
- 绿测（修复后，后端全量 `mvn -o test`）：BUILD SUCCESS；6 模块合计 **2634 测试，0 failures，0 errors，2 skipped**（common 46 / domain 72 / ai 530 / service 1371 / api 603 / app 12）；`DevicePreferenceServiceTest` 全部通过。
- 隔离目录清理：清理前复核为真实目录（非符号链接）、77 个符号链接全部内部（外指 0）、约 778M，已删除并确认 ABSENT。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `backend/counseling-domain/src/main/java/com/mindsafe/domain/mapper/DevicePreferenceMapper.java` | 新增 `updatePreferenceFields` 显式 SET 更新（允许可选字段为 null，带归属条件） |
| `backend/counseling-service/src/main/java/com/mindsafe/service/device/DevicePreferenceService.java` | 更新分支改调 `updatePreferenceFields` |
| `backend/counseling-service/src/test/java/com/mindsafe/service/device/DevicePreferenceServiceTest.java` | 更新/新增显式更新与清空持久化断言 |
| `reports/toc-preference-clear-fields-2026-12-26.md` | 本报告 |
| `design/12`、`design/05`、`TASK-TRACKER.md`、`BEACON.md`、`CHANGELOG.md`、发布/商用报告 | 同步 TOC-UP-021 / DOC-154 记录与基线 |

## 五、限制

- 本地无 Docker/可用隔离 PostgreSQL，未执行真实数据库行级更新回读；验证为 Mockito 调用断言 + Mapper 显式 SQL 静态核对，真实 DB 持久化待 CI `backend-build-test`（PostgreSQL 服务）或隔离环境确认。
- 未改变 API 路径/请求体契约；外部发布门禁不变。
