# 家长端同意管理页切换孩子授权状态竞态与二次确认残留修复（2026-12-21，DOC-141 / TOC-UP-013）

> 任务来源：继续按负责人「继续下一项家长端核心流程非安全缺陷审查与最小修复」指令，对 parent-h5 家长端核心流程做范围有限的非安全缺陷审查，选取校园家长端同意管理页的多孩子切换授权状态竞态与二次确认状态残留缺陷，先复现再最小修复并回归。
> 范围：仅 `frontend/parent-h5/src/pages/consent/index.tsx` 与 `frontend/parent-h5/src/test/ConsentPage.test.tsx`；无后端/API/schema 变更；全程合成数据、完全 mock `getConsentStatus`/`withdrawConsent`/认证/Taro 导航，不向真实服务发起请求，未实际撤回任何授权；未推送、未部署、未发布，未安装/下载软件或依赖、未配置凭据、未接触生产/真实数据。

## 一、缺陷与规格依据

- 规格与既有约定：
  - `design/12_家长端功能详细设计.md` §4.4 同意管理页：选择孩子后展示授权状态（状态/时间/版本），撤回同意为不可逆操作，必须二次确认（「确认撤回？此操作不可逆！」并提示冻结账号/删除画像）。
  - `design/his/73_家长端Taro跨端迁移_H5架构先行_方案与SPEC.md` AC-2：同意撤回需覆盖「选择孩子/二次确认/结果态」。
  - `frontend/parent-h5/src/pages/consent/index.tsx` 既有 `BUG-P-P04-01`（状态展示）与 `BUG-P-P05-01`（二次确认具体警示）修复。
- 代码证据（旧实现）：
  1. **切换孩子后旧授权状态覆盖当前孩子**：`useEffect` 中对 `getConsentStatus(selectedChild.userId)` 的 `.then/.catch/.finally` 无请求归属/序号保护。选中小明（`c1`）状态请求未返回时切到小红（`c2`），若 `c2` 先返回已授权、`c1` 后返回已撤回或旧版本，迟到的 `setConsentStatus(c1)` 会把当前「小红」的状态/时间/版本改回「小明」的值，并按错误状态显示/隐藏撤回按钮；旧请求的 `finally` 也会提前把 `statusLoading` 置 `false`，在新请求仍在加载时提前结束「加载中…」并可能展示错误状态或「状态查询失败」。
  2. **二次确认状态跨孩子残留**：`confirming` 只在 `handleWithdraw` 完成/取消时重置，切换孩子时没有重置。用户对小明点「撤回「小明」的授权」进入二次确认后，若改选小红，页面仍停留确认区并显示「确认撤回」按钮；此时点击「确认撤回」会以当前 `selectedChild`（小红）调用 `withdrawConsent`，相当于未经先点击「撤回「小红」的授权」即可能确认撤回另一个孩子。后端仍有身份/归属校验，非安全绕过，但属于不可逆操作的确认对象错误状态缺陷。
- 缺陷均为家长端核心流程的非安全 UI 状态/异步竞态正确性问题：授权状态必须属于当前选中孩子；切换孩子后不应保留上一个孩子的撤回确认状态。

## 二、修复内容

仅修改 `frontend/parent-h5/src/pages/consent/index.tsx`：

- 新增 `statusRequestSeqRef = useRef(0)`；授权状态查询 effect 每次执行递增 `requestSeq`，`.then`、`.catch`（查询失败置空不阻塞撤回）和 `.finally` 均仅在 `requestSeq === statusRequestSeqRef.current` 时更新 `consentStatus`/`statusLoading`；`selectedChild` 为空时同时复位 `statusLoading=false`。
- 新增 `handleSelectChild(child)`：点击当前已选孩子直接返回；切换孩子时 `setConfirming(false)` 并 `setSelectedChild(child)`，确保二次确认只针对当前仍选中的孩子。
- 保留原有二次确认文案、授权状态展示、撤回失败/成功结果态、未登录守卫与返回周报入口不变。

## 三、测试与证据（隔离副本）

### 3.1 隔离环境与链接/缓存核验

- 使用 `mktemp -d /tmp/mindsafe-parent-consent.XXXXXX` 原子创建唯一目录 `/tmp/mindsafe-parent-consent.3qVlKY`（解析路径 `/private/tmp/mindsafe-parent-consent.3qVlKY`）；复制 `parent-h5` 的 `src/`、`config/` 与配置/锁文件（不含既有 `coverage/`、`dist/`）、`frontend/shared`，`node_modules` 使用 `cp -cR` 克隆；未在原工作区运行测试。
- 核验副本内 **77 个符号链接**：`outside_tmp=0`、`into_original=0`，全部解析到 `/private/tmp/mindsafe-parent-consent.3qVlKY` 内。
- 工具输出配置核验：`vitest.config.ts` 使用 `__dirname` 与相对 `../shared/src`；`tsconfig.json` `noEmit: true`；Taro `outputRoot: 'dist'` 为相对路径。红测、绿测、tsc、build 均将 `HOME`、`XDG_CACHE_HOME`、`XDG_CONFIG_HOME`、`XDG_DATA_HOME`、`TMPDIR`、`npm_config_cache`、`npm_config_userconfig` 指向临时副本内新建目录；build 另设 `npm_config_offline=true`。
- **隔离限制**：已对临时副本与链接解析、可控环境变量做核验，但未做 OS 级沙箱/全文件系统审计，不能绝对证明所有外部缓存路径未被触碰；不将本地 mock 测试当作远程联调或上线验证。

### 3.2 红测记录（修复前，临时副本，完全 mock）

执行命令（真实退出码，环境重定向见 3.1）：

```text
./node_modules/.bin/vitest run src/test/ConsentPage.test.tsx > red.log 2>&1
RED_RC=1；Test Files 1 failed (1)；Tests 3 failed | 17 passed (20)
```

3 个新用例均直接因旧页目标行为失败：

- `切换孩子后旧孩子的迟到授权状态不覆盖当前孩子状态`：先选小明（`c1`，未返回）再选小红（`c2`），`c2` 返回后页面先显示 `v2.0`；随后迟到 `c1` 返回已撤回/`v1.0`，`ConsentPage.test.tsx:266` 找不到 `v2.0` —— 旧页被迟到旧授权状态覆盖为小明的「已撤回 / v1.0」。
- `切换孩子后旧孩子迟到完成不提前结束新孩子授权状态加载`：`c1` 与 `c2` 均未返回时选中 `c2`，迟到 `c1` 完成（已撤回）后，`ConsentPage.test.tsx:295` 找不到 `加载中...` —— 旧页旧请求 `finally` 提前结束加载并展示旧「已撤回」。
- `撤回二次确认期间切换孩子：重置确认状态，不误撤回新选孩子`：对小明点撤回进入「确认撤回」后改选小红，`ConsentPage.test.tsx:320` 找不到 `/撤回「小红」的授权/` —— 旧页保留了对小明的确认区/确认按钮，未恢复为「撤回小红」入口（且 `withdrawConsent` 未被调用）。

### 3.3 绿测、类型检查与构建（修复后，同一隔离副本，真实退出码）

```text
# 定向
./node_modules/.bin/vitest run src/test/ConsentPage.test.tsx > targeted-green.log 2>&1
TARGETED_RC=0；Test Files 1 passed (1)；Tests 20 passed (20)

# 全量回归
./node_modules/.bin/vitest run > full-green.log 2>&1
VITEST_RC=0；Test Files 28 passed (28)；Tests 257 passed (257)

# 类型检查
./node_modules/.bin/tsc --noEmit > tsc-green.log 2>&1
TSC_RC=0

# 生产构建（npm_config_offline=true）
./node_modules/.bin/taro build --type h5 > build.log 2>&1
BUILD_RC=0（webpack 5.91.0 compiled with 1 warning：既有 entrypoint size 警告）
```

- 新增覆盖：切换孩子后旧状态迟到不覆盖当前孩子、旧请求迟到完成不提前结束新孩子加载、二次确认期间切换孩子重置确认且不调用撤回；原有 17 个同意管理测试（授权说明/选择孩子/状态展示/已撤回终态/二次确认文案/撤回成功/失败/取消/异常文案/返回等）全部保留通过。
- 测试 `beforeEach` 增加 `withdrawConsent`/`getConsentStatus` 的 `mockClear()`，避免跨用例调用历史污染断言。
- 从临时副本复制回原工作区的两个文件已用 `cmp` 核对与已测副本一致。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `frontend/parent-h5/src/pages/consent/index.tsx` | 授权状态请求序号防迟到覆盖/提前结束加载；切换孩子重置二次确认、同孩子点击不重复选择 |
| `frontend/parent-h5/src/test/ConsentPage.test.tsx` | 新增 3 个红→绿回归测试（迟到状态覆盖、迟到完成提前结束加载、确认状态跨孩子残留）并清理 mock 调用历史 |
| `reports/toc-consent-child-switch-state-2026-12-21.md` | 本报告 |
| `design/TASK-TRACKER.md`、`design/BEACON.md`、`design/12_家长端功能详细设计.md`、`design/05_系统测试指导.md`、`reports/toc-release-readiness-2026-12-20.md`、`CHANGELOG.md` | 同步 TOC-UP-013 / DOC-141 记录与测试基线 |

## 五、任务清单阻塞（未绕过）

与上一轮相同，ToC 清单剩余项均无外部可执行条件：阿里云真实短信凭证/模板与法务口径（红线 #7）、`ENCRYPTION_ENABLED=false` 加密与迁移决策（红线 #2/#3）、硬件真机 HW-008/009/012/013（无板卡）、远程备份卷 `deploy_dbbackups`、`report/online` 首次注册信任边界设计审批、固件显式 mode 入口（缺 UI/IPC 规格与硬件）、TD-009/TD-010 远程发布验证（本轮禁止推送/部署/发布/接触生产数据）。

## 六、清理

- 临时目录 `/tmp/mindsafe-parent-consent.3qVlKY` 由本轮 `mktemp -d` 新建；清理前已核验其内容仅包含本轮创建的副本、日志与重定向缓存目录（`.npmrc`、`cache`、`config`、`data`、`home`、`npm-cache`、`tmp`、`frontend`），实际路径解析为 `/private/tmp/mindsafe-parent-consent.3qVlKY`，随后已删除该目录（验证 `TMP_REMOVED`，且无残留 `mindsafe-parent-consent.*` 目录）。
- 未主动清理或修改项目既有 `target/`、`dist/`、`coverage/` 或其他预存构建产物；仅新增本报告并按 §四 更新文档记录。`git status` 仅显示本轮源码/文档修改，不能据此证明被忽略产物或外部缓存完全未被写入（见 §3.1 隔离限制）。
