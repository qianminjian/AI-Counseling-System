# toC 家长端设备偏好面板修复（2026-12-20，DOC-138 / TOC-UP-010）

> 任务来源：按现有 ToC 任务清单核对后，剩余事项均为外部阻塞/需负责人决策（见 §五）；按补充指令转审现有 toC 核心流程，发现 `frontend/parent-h5` 设备偏好面板具体缺陷，先复现再作最小修复并回归。
> 范围：仅 `frontend/parent-h5/src/pages/toc-devices/index.tsx` 与 `frontend/parent-h5/src/test/toc.test.tsx`；无后端/API/schema 变更；未推送、未部署、未发布；未安装/下载软件或依赖、未配置凭据、未接触生产/真实数据。

## 一、缺陷与规格依据

- 规格依据：`design/his/85`（toC-AC-6 远程管理：音量/音色/对话偏好）、`design/12`（TOC-006 偏好面板/偏好读写仅允许家庭已绑定设备）、`design/doing/100`（TOC-006）；后端 `TocPreferenceController` 提供 `GET/PUT /api/v1/toc/devices/{deviceCode}/preferences`；前端 `services/device.ts` 已导出 `getTocPreferences` / `setTocPreferences`。
- **旧代码缺陷（直接证据）**：`TocDevicesPage.togglePref` 仅切换面板显示，从未调用 `getTocPreferences`；面板总是以 `volume=60 / voicePersona=xiaoxing / dialoguePref=gentle` 初始化，点击“保存偏好”即用这些默认值 PUT，可能覆盖服务端已有偏好。隔离红测直接复现：GET mock 返回已保存偏好（80/bobo/energetic）时，旧页仍显示 `音量（0-100）：60`，测试失败。
- **旧页未调用 GET 的事实边界**：旧页不存在“将加载失败当作默认值”或已有的 GET 切换/重开竞态。新增加载流程后才有以下两类风险，本次将其作为新增流程的防护实现：
  1. 按后端语义区分无偏好与加载失败：后端无偏好为 `RESOURCE_NOT_FOUND`（code 10003）+ message `该设备无偏好设置`；同 errorCode 10003 的 `设备不存在`、权限错误、网络错误等均为加载失败。无偏好时使用默认值并允许首次保存；加载失败时显示错误且不渲染保存按钮/禁止提交，避免默认值覆盖已有设置。
  2. 新增请求序号保护：切换设备或关闭重开时，迟到的旧 GET 响应必须被忽略，不能覆盖当前面板。
- **保存竞态**：
  - 红测直接复现：旧页重复点击保存会发出 **2 次 PUT**（red3 断言期望 1 次、实际 2 次失败）；保存期间仍可点击修改选项（red3 在 `toc.test.tsx:423` 断言失败，失败发生在 `fireEvent.click(screen.getByText('30'))` 之后，DOM 显示 `音量（0-100）：30`，直接复现保存期间草稿被改选）。
  - 静态发现（非旧页红测直接复现，绿测覆盖）：旧页 `handleSavePref` 完成后无条件 `setPrefMsg`，切换设备/关闭重开时旧保存响应可能污染新面板；新加载流程下，同设备旧保存尚在途时重开若直接 GET 可能读到旧值而后续 PUT 才落库。修复采用保守策略：同设备禁止并发 PUT；保存期间锁定草稿编辑；保存成功/失败响应仅在请求仍属于当前面板（同一请求序号）时更新提示；同设备重开时先等待在途 PUT 结束再 GET 最新值；旧保存完成不关闭/不覆盖新面板。

## 二、修复内容

- `frontend/parent-h5/src/pages/toc-devices/index.tsx`：
  - 新增 `loadPreferences`：展开面板时调用既有 `getTocPreferences(deviceCode)`，加载中显示“正在加载偏好…”；成功后回填已保存的音量/音色/对话偏好（音量 0 保留为合法值）；`isNoPreferencesError` 仅将 `ApiError(code=10003, message 含“无偏好设置”)` 视为无偏好并使用默认值；其它失败进入 `error` 状态，显示“偏好加载失败，请稍后重试”，不渲染保存入口。
  - `prefRequestSeq` 请求序号 + 卸载清理：切换设备/关闭重开/卸载时递增，迟到 GET 响应直接丢弃。
  - `pendingSavesRef` 按设备记录在途保存 Promise：同一设备重复保存直接拒绝并禁用保存按钮；同设备重开时 `loadPreferences` 先等待在途保存结束再 GET；保存结果使用请求序号校验，过期成功/失败提示不污染新面板。
  - `editPref` 在保存期间锁定音量/音色/对话偏好选项修改，避免旧保存成功提示让未保存的新草稿看起来已保存。
  - 保存按钮新增 `disabled={saving}`。

## 三、测试与证据（隔离副本）

### 3.1 隔离环境与符号链接/输出路径核验

- 使用原子唯一目录：`mktemp -d /tmp/mindsafe-toc-prefs.XXXXXX` → `/tmp/mindsafe-toc-prefs.7uhrYu`。复制 `frontend/parent-h5` 的 `src/`、`config/`、`babel.config.cjs`、`package.json`、`package-lock.json`、`project.config.json`、`tsconfig.json`、`vitest.config.ts`（未复制既有 `coverage/`、`dist/`）及 `frontend/shared`；`node_modules` 使用 `cp -cR` 克隆到临时副本。未在原 `frontend/parent-h5` 目录内运行测试/构建，未改动既有 target/报告/缓存。
- 链接核验：遍历临时副本内 **77 个符号链接**，`outside_tmp=0`、`into_original=0`，全部解析到 `/tmp/mindsafe-toc-prefs.7uhrYu` 内。
- 工具配置/输出路径审查：`vitest.config.ts` 使用 `__dirname` 本地 alias 与相对 `../shared/src`；`tsconfig.json` 为 `noEmit: true`；Taro `config/index.ts` `outputRoot: 'dist'` 为相对路径；实际测试/构建日志中的 root 显示为 `/private/tmp/mindsafe-toc-prefs.7uhrYu/parent-h5`。
- 绿测/全量/tsc/build 运行时将 `HOME`、`XDG_CACHE_HOME`、`XDG_CONFIG_HOME`、`XDG_DATA_HOME`、`TMPDIR`、`npm_config_cache`、`npm_config_userconfig` 全部指向临时副本内新目录；build 另设 `npm_config_offline=true`。
- **隔离限制（如实记录）**：首轮红测 red.log 已在临时副本及 COW 克隆的 node_modules 中执行且链接核验通过，但该轮尚未设置 HOME/XDG/npm 缓存环境变量重定向；因此**无法绝对证明该轮所有系统/用户级缓存写入路径均被隔离**。red2/red3 及后续绿测/类型检查/构建使用同一临时副本，并已按 3.1 设置 HOME/XDG/TMPDIR/npm 缓存重定向（以实际执行命令为准）。本轮未主动清理或修改项目既有 `target/`、`dist/`、`coverage/`、报告等预存产物；原工作区 `git status` 仅显示本轮两处源码文件修改，但 `git status` 不能覆盖被忽略产物或外部缓存，因此不据此证明这些位置完全未被写入。不将隔离副本测试描述为上线/联调或生产验证。

### 3.2 红测记录（修复前，临时副本）

- 第一轮（新增 4 个加载/竞态测试）：`Tests 4 failed | 33 passed (37)`。
  - 直接目标失败：预置已保存偏好 80 时旧页找不到 `音量（0-100）：80`（仅显示默认 60）；加载失败错误态找不到 `偏好加载失败，请稍后重试`（旧页无加载失败态）。
  - 另两个加载竞态用例因旧页无“正在加载偏好…”而失败，属于新加载流程测试前置条件失败，不宣称旧页已有 GET 竞态。
- 第三轮（加入保存竞态测试并修正 mock 隔离后）：`Tests 9 failed | 33 passed (42)`。
  - 直接红测命中：加载已保存偏好失败；加载失败错误态缺失；**重复点击保存调用 PUT 2 次（断言 1 次失败）**；**保存期间点击 30 后找不到 80（旧页允许修改草稿）**。
  - 前置条件失败（不当作对应竞态已直接复现）：切换设备旧保存响应、关闭重开旧保存响应、同设备重开等待在途 PUT、迟到旧 GET 等用例在旧页先因无加载流程找不到 `音量（0-100）：80` / `正在加载偏好…`；这些保存/重开竞态与等待顺序标记为静态发现，由修复后绿测覆盖。
- 第二轮备注：red2 曾因失败用例留下 `mockImplementationOnce` 队列使一个既有用例超时（`10 failed | 32 passed`）；测试全局 `beforeEach` 重置 `mockGetPrefs`/`mockSetPrefs` 实现后消除（red3 为上示 9 failed），该现象属测试夹具污染，非产品缺陷。

### 3.3 绿测、类型检查与构建（修复后，同一隔离副本，真实退出码）

在临时副本 `cd /tmp/mindsafe-toc-prefs.7uhrYu/parent-h5`，环境重定向如上，分别直接执行并捕获退出码（不经由 tail 管道推断结果）：

```text
# 定向测试
./node_modules/.bin/vitest run src/test/toc.test.tsx > targeted-green.log 2>&1
TARGETED_RC=0；Test Files 1 passed (1)；Tests 43 passed (43)

# 全量回归
./node_modules/.bin/vitest run > full-green.log 2>&1
VITEST_RC=0；Test Files 28 passed (28)；Tests 247 passed (247)

# 类型检查
./node_modules/.bin/tsc --noEmit > tsc-green.log 2>&1
TSC_RC=0

# 生产构建（npm_config_offline=true）
./node_modules/.bin/taro build --type h5 > build.log 2>&1
BUILD_RC=0（webpack 5.91.0 compiled with 1 warning：既有 entrypoint size 337 KiB 超过建议 244 KiB）
```

- 测试文件 `toc.test.tsx` 新增 11 个用例（原 32 → 43）：加载已保存偏好、无偏好 10003 语义、同 errorCode 10003 的“设备不存在”失败态、泛网络错误失败态、切换设备迟到 GET、同设备关闭重开迟到 GET、同设备保存尚在途时重开等待 PUT 后 GET、同设备重复保存去重、保存期间锁定草稿、保存中切换设备旧成功响应不覆盖新面板、关闭重开后旧保存失败响应不覆盖新面板。
- 后端代码/契约未改；`TocPreferenceControllerTest` 的现有语义（无偏好 404 code 10003）作为接口依据，未将本地单元测试当作远程联调或上线验证。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `frontend/parent-h5/src/pages/toc-devices/index.tsx` | 偏好面板加载已保存值/区分无偏好与加载失败/请求序号与保存串行化/草稿锁定 |
| `frontend/parent-h5/src/test/toc.test.tsx` | 新增 11 个加载、错误语义、竞态与保存串行化测试；全局 mock 重置 |
| `reports/toc-preference-panel-fix-2026-12-20.md` | 本报告 |
| `design/TASK-TRACKER.md`、`design/BEACON.md`、`design/12_家长端功能详细设计.md`、`design/05_系统测试指导.md`、`CHANGELOG.md` | 同步 TOC-UP-010 / DOC-138 记录与测试基线 |

## 五、任务清单核对与阻塞（本轮未绕过）

在动手前核对 `TASK-TRACKER.md` §§三十七/三十八/三十九、`doing/100/101/102`：TD/TOC-UP/HW 可本地实施项均已完成（TOC-UP-001~009、HW-001~007/010/011），剩余事项均受阻，因此按补充指令执行现有流程缺陷审计并做上述最小修复：

| 阻塞项 | 依据 | 下一步 |
|--------|------|--------|
| 阿里云真实短信凭证/签名/专用预警模板 + 告知/预警/非诊断法务口径（红线 #7） | `doing/102` B5/剩余发布门禁；`reports/toc-release-readiness-2026-12-20.md` 记录远程仍 `SMS_PROVIDER=logging`、`MINDSAFE_SMS_ALIYUN_ALERT_TEMPLATE_CODE` 为空；当前无凭据/不能配置凭据 | 项目负责人提供凭证模板并完成法务复核后再启用 `aliyun` 与关闭日志回显 |
| `ENCRYPTION_ENABLED=false` 加密开启与存量迁移决策（红线 #2/#3） | 同上；涉及配置/数据迁移审批 | 负责人/合规确认开启方案与迁移窗口后另行执行 |
| 硬件真机 HW-008/009/012/013（录音格式、播放链路、烧录 E2E、冻结） | `doing/101` 记录本机无 ESP32-S3 串口设备；`TASK-TRACKER` §三十八待连接硬件 | 连接板卡后按 doing/101 Step 0/5/6 执行 E2E-01~13 |
| 远程备份卷 `deploy_dbbackups` 探测/清理 | `reports/toc-release-readiness-2026-12-20.md` §4.3；涉及远程环境，用户禁止连接/部署/修改 | 远程运维设置 `BACKUP_VOLUME=mindsafe_dbbackups` 或获批后清理旧卷 |
| `report/online` 首次免 token 注册的信任边界（协议级） | `doing/102` §4.5/发布就绪报告；属于协议/固件设计增强，未获设计审批 | 另立设计提案评估 SN↔deviceCode 派生绑定或配对证明 |
| 固件显式 mode 选择入口（doing/102 Phase B 后续 / doing/100 P1） | `doing/102` §1.3/Phase B 明确“显式 mode 入口随后续”；无具体 UI/IPC 验收规格与硬件 | 先补设计/交互与协议规格，再在硬件联调阶段实施 |
| TD-009/TD-010 剩余发布/远程验证 | 用户本轮明确禁止推送、部署、发布、接触生产/真实数据；真机 E2E 依赖硬件 | 在获得授权并连接硬件后进行远程 UAT/试点发布 |

## 六、清理

- 临时目录 `/tmp/mindsafe-toc-prefs.7uhrYu` 由本轮 `mktemp -d` 新建，已确认路径并删除（含副本、日志、临时构建输出与重定向缓存）。本轮未主动清理或修改项目既有 `target/`、`dist/`、`coverage/`、报告或其他预存产物；由于未逐项审计被忽略产物及外部缓存，不对其未被写入作绝对保证（见 3.1 隔离限制）。两处源码修改已本地提交（未推送）。
