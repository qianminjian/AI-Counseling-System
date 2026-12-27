# `report/online` 首次注册信任边界加固（2026-12-27，DOC-174 / TOC-UP-038）

> 任务来源：负责人 2026-12-27 指令「`report/online` 信任边界：实施，硬件相关的工作留到后面统一处理」。
> 范围：仅服务端 `DeviceService.reportOnline` + 单测 + 设备模拟器回归脚本；未改固件/硬件相关代码（按负责人要求留待后续统一处理）；未改 API 路径/响应形状/数据库 schema。

## 一、缺陷与边界

- 既有设计：`POST /api/v1/device/report/online` 首次上线免 token 自动注册设备并下发 `deviceToken`/`deviceSecret`；已存在设备回连需携带有效 token。
- 遗留风险（`reports/toc-release-readiness-2026-12-20.md` 等已登记）：首次注册无硬件证明，若仅凭公开 deviceCode（机身二维码/页面展示）或任意 SN 抢先注册，可抢占真实设备的凭证，后续家长绑定后攻击者可能以设备身份拉取配置/孩子列表。
- 兼容性事实：`DeviceCodeUtil.generate(sn)` 已确定性由出厂 SN 派生 11 位设备码（10 位 base32 + Luhn 校验位）；固件预置的设备码由 `scripts/gen-device-code.py --sn` 生成，设备模拟器默认也按 SN 派生，因此可在不改协议字段/固件的前提下先收紧服务端校验。

## 二、实施内容

- `DeviceService.reportOnline`：
  1. 保留既有设备码格式校验、SN 非空校验；
  2. 新增 SN 长度 ≤ 32 校验（避免超 `varchar(32)` 触发数据库 500）；
  3. **新增派生一致性校验**：`DeviceCodeUtil.generate(sn).equals(deviceCode)`，不匹配返回 400「设备码与 SN 不匹配」，在查询/写入设备表前拒绝（防止仅凭公开 deviceCode 用任意 SN 抢先注册）；
  4. 已存在设备在 token 校验通过后，额外校验 `device.getSn()` 与上报 SN 一致（不一致返回 400「设备 SN 与登记不一致」），防止已登记设备被冒用/串码。
- `tests/e2e/toc-device-sim.py`：在设备首次上线前新增负向检查——伪造 `sn + "-tampered"` 调用 `report/online` 应被 400 拒绝（不落库），随后使用正确 SN 正常注册。
- 未改范围：`report/renew`、`config/pull`、`dialogue/session` 等协议不变；固件端无需改动（现有预置派生关系满足校验）。

## 三、测试与验证

- 隔离副本 `/private/tmp/mindsafe-impl-4Y9xZO`（mktemp 新建，前端 node_modules 克隆后符号链接 116 个全部内部、外指 0；离线执行）：
  - 红测：`DeviceServiceTest` 31 tests，3 failures（新增用例：派生不匹配、超长 SN、已存在设备 SN 不一致全部失败）。
  - 绿测：`DeviceServiceTest` **31 passed**（含既有 reportOnline/绑定/解绑/配置拉取用例）；后端全量单测 **2646 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**（common 46 / domain 72 / ai 530 / service 1383 / api 603 / app 12）。
- 生产验证（2026-12-27）：最新后端镜像部署 healthy 后，真实环境设备模拟器运行 **PASS=64 FAIL=0**，其中新增项「设备码与 SN 不匹配上报被拒（400）」通过（日志第 13 行）。

## 四、限制与后续

- 派生校验可阻断「仅凭公开 deviceCode 任意 SN 抢注」与已登记设备 SN 串用；但在设备码与 SN 均可被攻击者获知的情况下，首次注册仍缺少硬件级证明/配对证明（如出厂预置密钥、配对码/云端预配绑定、可信制造注入等），需硬件/固件/产线后续统一设计。
- 本次未改固件；真机 HW-008/009/012 与 E2E-01~13 仍需板卡。
- 设计文档已同步：`design/doing/100_终端对话版本_ESP32-S3硬件接入方案与SPEC.md`（信任边界实施注记）及主设计/任务跟踪记录。

## 五、变更文件

| 文件 | 变更 |
|------|------|
| `backend/counseling-service/src/main/java/com/mindsafe/service/device/DeviceService.java` | reportOnline 增加 SN 长度、SN↔deviceCode 派生一致、已登记 SN 一致校验 |
| `backend/counseling-service/src/test/java/com/mindsafe/service/device/DeviceServiceTest.java` | 新增 3 个回归用例并同步既有用例 SN 夹具 |
| `tests/e2e/toc-device-sim.py` | 新增伪造 SN 抢先注册 400 负向检查 |
| `reports/toc-trust-boundary-report-online-2026-12-27.md` | 本报告 |
