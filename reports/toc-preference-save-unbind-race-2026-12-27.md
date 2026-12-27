# toC 设备偏好保存与解绑并发残留修复（2026-12-27，DOC-180 / TOC-UP-041）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」；审查设备偏好 PUT 与家庭解绑并发交错，按隔离边界先红后绿修复。
> 范围：`TocDeviceService`、`TocPreferenceController` 及对应单测；无 schema/API 路径/`.env` 变更；未推送、未部署、未发布（生产仍运行上一已验证版本）。

## 一、缺陷与证据（修复前）

- 代码事实：
  - `TocPreferenceController.set`：先 `tocDeviceService.requireFamilyDevice(familyAccountId, deviceCode)`，再调用 `preferenceService.setPreferences(...)` 写偏好；
  - `TocDeviceService.unbind`（@Transactional）：`requireFamilyDevice` → `deviceService.unbind`（绑定置 UNBOUND、设备 ONLINE_UNBOUND）→ `preferenceService.deletePreferences` 删除偏好。
- 并发交错：偏好 PUT 通过归属校验后、写入之前，家长在另一页面/请求执行解绑：解绑提交（绑定 UNBOUND + 删除偏好）后，PUT 继续写入偏好行，导致设备已解绑但该家庭对该设备仍残留偏好记录（隐私删除/换绑场景的残留面，且可能影响后续同设备绑定/审计）。
- 既有测试只覆盖串行「先校验后写入」及跨家庭拒绝，未覆盖写入期间被解绑的竞态。

## 二、修复内容

- `TocDeviceService` 新增 `setPreferences(familyAccountId, deviceCode, volume, voicePersona, dialoguePref)`：
  1. 写入前 `requireFamilyDevice` 校验家庭归属；
  2. 调用 `DevicePreferenceService.setPreferences` 写入；
  3. 写入后再次 `requireFamilyDevice` 复核；若期间设备已被解绑/移除，调用 `preferenceService.deletePreferences` 清理刚写入的偏好并抛出原业务异常。
  - 交错分析：解绑流程中绑定状态先被置为 UNBOUND，之后才删除偏好；PUT 写后复核若看到 UNBOUND 会自行清理并报错；若复核时绑定仍 ACTIVE，则解绑随后执行的 deletePreferences 会删除 PUT 写入的偏好。两条顺序均不会留下已解绑设备的孤儿偏好（单条语句自动提交模式下）。
- `TocPreferenceController.set` 改为委托 `tocDeviceService.setPreferences(...)`（保留音量解析/错误转换不变）；`get` 逻辑不变。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-obs-44YLjW`）

- 隔离边界同 DOC-179（mktemp 新建、realpath 一致非符号链接、0 符号链接、`mvn -o` 离线、缓存重定向；原树产物未触碰）。
- 红测（修复前）：`TocDeviceServiceTest.setPreferencesDelegatesAndRechecksOwnership` 失败（归属复核仅 1 次，期望 2 次）；`setPreferencesCleansUpWhenUnbindRaceDetected` 未清理偏好（测试夹具初次的 `Map.of(null)` NPE 已修正为可变空 Map 后确认原实现缺少复核/清理）。
- 绿测（修复后）：
  - `TocDeviceServiceTest` **9 passed**（新增 2 个 TOC-UP-041 用例）
  - `TocPreferenceControllerTest` **5 passed**（委托服务、音量越界 400、跨家庭拒绝、查询无偏好 404 等）
  - `TocObservationServiceTest` **7 passed**（同批回归）
  - 后端全量单测 **2650 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**（common 46 / domain 72 / ai 530 / service 1387 / api 603 / app 12）。
  - 真实 PostgreSQL 集成 `TocPostgresIntegrationIT` **6 tests / 0 failures**（重新安装最新模块后复跑）。
- 清理：隔离 PostgreSQL 已停止（pg_isready 确认），副本删除确认 **ABSENT**。

## 四、限制

- 未做真实并发压测；并发交错安全性由前后双校验 + 清理逻辑与解绑写序推导 + 单测验证，剩余极窄情况（外部直接改库/多语句间故障）未覆盖。
- 未改变偏好校验/API 响应形状；前端无需改动。

## 五、变更文件

| 文件 | 变更 |
|---|---|
| `backend/counseling-service/src/main/java/com/mindsafe/service/toc/TocDeviceService.java` | 新增 `setPreferences`：写入前后家庭归属校验，竞态时清理偏好并抛错 |
| `backend/counseling-api/src/main/java/com/mindsafe/api/controller/TocPreferenceController.java` | `set` 委托 `tocDeviceService.setPreferences` |
| `backend/counseling-service/src/test/java/com/mindsafe/service/toc/TocDeviceServiceTest.java` | 新增归属复核与并发解绑清理 2 用例 |
| `backend/counseling-api/src/test/java/com/mindsafe/api/controller/TocPreferenceControllerTest.java` | 同步 set 委托断言 |
| `reports/toc-preference-save-unbind-race-2026-12-27.md` | 本报告 |
