# toC 隐私控制页删除后跳转与失败处理修复（2026-12-20，DOC-139 / TOC-UP-011）

> 任务来源：按现有 ToC 任务清单核对后，剩余项均外部受阻（见 §五）；按负责人要求，对学生端/家长端核心流程做范围有限的非安全缺陷审查，选取 parent-h5 隐私控制页删除成功后的行为缺陷，先复现再最小修复并回归。
> 范围：仅 `frontend/parent-h5/src/pages/toc-privacy/index.tsx` 与 `frontend/parent-h5/src/test/toc.test.tsx`；无后端/API/schema 变更；全程合成数据、完全 mock 的删除请求与导航，未向任何真实账户/服务发出删除请求；未推送、未部署、未发布，未安装/下载软件或依赖、未配置凭据、未接触生产/真实数据。

## 一、缺陷与规格依据

- 规格依据：`design/12_家长端功能详细设计.md` §5.1 隐私控制（TOC-007）："数据预览（手机号脱敏）+ 删除不可逆（TocDataEraser：解绑全部设备 + 删档案 + 账号 DISABLED，X-Confirm；**成功清本地会话跳登录**）"；`design/his/85` toC-AC-7 隐私控制（删除后数据不可恢复）。
- 代码证据（旧实现）：
  - `TocPrivacyPage.handleDelete` 删除成功后执行 `clearTocSession()`，但**从未调用 `Taro.reLaunch`/其他导航跳转登录页**；页面继续停留且删除危险卡片仍渲染，用户还可再次触发删除入口（删除后账号已 DISABLED，实际只会在后续请求失败/触发会话过期）。
  - 初始实现注释也写明"删除成功后账号已禁用，提示后返回登录页"，但未实现跳转（commit 历史可查）。
- 失败语义审查：
  - 若把 `clearTocSession` 和 `Taro.reLaunch` 放在同一个删除 try/catch 中，删除请求已成功时，本地清理异常或导航异常会被误报为"删除失败"，并重新暴露删除入口，存在诱导重复删除风险；因此修复将删除请求与成功后的清理/导航分离。
  - **实际清理实现的限制（按代码证据）**：`services/toc.ts` 的 `clearTocSession()` 调用 `tocTokens.clear()` → `sessionStorageImpl.remove()`；`platform/storage.ts` 的 `sessionStorageImpl.remove` 内部 `try/catch` 吞掉 `SecurityError` 并返回 void，因此 **H5 浏览器存储静默清理失败无法通过现有接口可靠检测**。外层 `try/catch` 只能捕获 `clearTocSession` 同步抛出的异常（例如未来适配器实现异常或测试 mock）；本次不扩大共享 `PlatformStorage`/`TokenStorage` 接口，也不宣称能检测所有清理失败。修后对"抛出异常"路径给出不误报删除失败、不自动跳转和重试清理的安全恢复路径；对静默失败的限制如实记录，不虚假声称"已确认清理成功"。

## 二、修复内容

- `frontend/parent-h5/src/pages/toc-privacy/index.tsx`：
  - 保持现有二次确认流程（`删除全部数据` → `确认删除？此操作不可恢复` → 确认/取消）。
  - `handleDelete` 拆分删除请求与成功后续：仅删除请求失败时设置 `error`；删除成功后设置成功 `notice`、清空 `overview`、关闭确认、标记 `deleted=true`、隐藏删除卡片（防止重复删除），再尝试清理本地会话。
  - 新增 `navigateToLogin()`：调用 `Taro.reLaunch({ url: '/pages/toc-login/index' })`（与退出登录路径一致），捕获跳转拒绝/异常后设置 `redirectError` 并保留可重试按钮，不把跳转失败反向记为删除失败。
  - 新增 `tryClearSession()`：`clearTocSession()` 同步抛出异常时显示"数据已删除，但本地登录状态清理失败…"警告、不自动跳转、不声称清理成功，并提供"重试清理并前往登录页"按钮；静默吞错限制见 §一。
  - 删除成功后展示"数据已删除"状态卡片与"前往登录页"按钮；保留原有顶部成功提示。

## 三、测试与证据（隔离副本）

### 3.1 隔离环境与链接/缓存核验

- 使用 `mktemp -d /tmp/mindsafe-toc-privacy.XXXXXX` 原子创建唯一目录 `/tmp/mindsafe-toc-privacy.WJAfvT`；复制 `parent-h5` 的 `src/`、`config/` 与配置/锁文件（不含既有 `coverage/`、`dist/`）、`frontend/shared`，`node_modules` 使用 `cp -cR` 克隆；未在原工作区运行测试。
- 核验副本内 **77 个符号链接**：`outside_tmp=0`、`into_original=0`，全部解析到 `/tmp/mindsafe-toc-privacy.WJAfvT` 内。
- 工具输出配置核验：`vitest.config.ts` 使用 `__dirname` 与相对 `../shared/src`；`tsconfig.json` `noEmit: true`；Taro `outputRoot: 'dist'` 为相对路径。红测、绿测、tsc、build 均将 `HOME`、`XDG_CACHE_HOME`、`XDG_CONFIG_HOME`、`XDG_DATA_HOME`、`TMPDIR`、`npm_config_cache`、`npm_config_userconfig` 指向临时副本内新建目录；build 另设 `npm_config_offline=true`。
- **隔离限制**：已对临时副本与链接解析、可控环境变量做核验，但未做 OS 级沙箱/全文件系统审计，不能绝对证明所有外部缓存路径未被触碰；不将本地 mock 测试当作远程联调或上线验证。

### 3.2 红测记录（修复前，临时副本，完全 mock）

执行命令（真实退出码，环境重定向见 3.1）：

```text
./node_modules/.bin/vitest run src/test/toc.test.tsx > red.log 2>&1
RED_RC=1；Test Files 1 failed (1)；Tests 3 failed | 43 passed (46)
```

- `删除成功：清空本地会话并跳转登录页（TOC-007 设计行为）`：在 `mockClearTocSession` 已被调用后，`mockReLaunch` 未被以 `{url:'/pages/toc-login/index'}` 调用而失败——**直接复现旧页删除成功不清跳转登录页**。
- `删除成功但跳转失败：不误报删除失败、隐藏删除入口并支持重试登录跳转`：旧页找不到 `/页面跳转失败/`——原因是旧页根本没有导航/跳转失败处理；该用例的**跳转失败处理属静态发现 + 修复后绿测覆盖**，不表述为旧页已有导航异常被直接复现。
- `删除成功但 clearTocSession 抛异常（适配器异常路径）`：旧页找不到 `/本地登录状态清理失败/`（旧页把异常放入删除 try/catch 且无恢复提示）；该用例仅覆盖同步抛异常路径，**不代表真实 H5 静默清理失败可被检测**。

### 3.3 绿测、类型检查与构建（修复后，同一隔离副本，真实退出码）

```text
# 定向
./node_modules/.bin/vitest run src/test/toc.test.tsx > targeted-green.log 2>&1
TARGETED_RC=0；Tests 46 passed (46)

# 全量回归
./node_modules/.bin/vitest run > full-green.log 2>&1
VITEST_RC=0；Test Files 28 passed (28)；Tests 250 passed (250)

# 类型检查
./node_modules/.bin/tsc --noEmit > tsc-green.log 2>&1
TSC_RC=0

# 生产构建（npm_config_offline=true）
./node_modules/.bin/taro build --type h5 > build.log 2>&1
BUILD_RC=0（webpack 5.91.0 compiled with 1 warning：既有 entrypoint size 警告）
```

- 测试包含：删除成功二次确认与调用、成功清会话并跳转、跳转失败不误报删除失败且隐藏删除入口并重试、`clearTocSession` 抛异常路径不误报失败/不自动跳转/可重试清理、删除失败不清会话/不跳转/不误报成功、取消不调用删除。
- 实际 H5 `sessionStorageImpl.remove` 静默吞错不可检测的限制已记录，不将 mock 抛错测试等同于真实存储清理失败检测。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `frontend/parent-h5/src/pages/toc-privacy/index.tsx` | 删除成功后跳转登录、隐藏删除入口、区分删除失败/跳转失败/清理异常并提供重试 |
| `frontend/parent-h5/src/test/toc.test.tsx` | 新增 3 个隐私控制流程测试（success redirect / nav failure / clear throw）并保持失败/取消断言 |
| `reports/toc-privacy-post-delete-navigation-2026-12-20.md` | 本报告 |
| `design/TASK-TRACKER.md`、`design/BEACON.md`、`design/12_家长端功能详细设计.md`、`design/05_系统测试指导.md`、`reports/toc-release-readiness-2026-12-20.md`、`CHANGELOG.md` | 同步 TOC-UP-011 / DOC-139 记录与测试基线 |

## 五、任务清单阻塞（未绕过）

与上一轮相同，ToC 清单剩余项均无外部可执行条件：阿里云真实短信凭证/模板与法务口径（红线 #7）、`ENCRYPTION_ENABLED=false` 加密与迁移决策（红线 #2/#3）、硬件真机 HW-008/009/012/013（无板卡）、远程备份卷 `deploy_dbbackups`、`report/online` 首次注册信任边界设计审批、固件显式 mode 入口（缺 UI/IPC 规格与硬件）、TD-009/TD-010 远程发布验证（本轮禁止推送/部署/发布/接触生产数据）。

## 六、清理

- 临时目录 `/tmp/mindsafe-toc-privacy.WJAfvT` 由本轮 `mktemp -d` 新建；清理前已核验其内容仅包含本轮创建的副本、日志、临时构建输出与重定向缓存，且实际路径解析为 `/private/tmp/mindsafe-toc-privacy.WJAfvT`，随后已删除该目录（验证 `TMP_REMOVED`，无残留同名目录）。
- 未主动清理或修改项目既有 `target/`、`dist/`、`coverage/`、报告或其他预存产物；`git status` 仅显示本轮源码/文档修改，不能据此证明被忽略产物或外部缓存完全未被写入（见 §3.1 隔离限制）。
