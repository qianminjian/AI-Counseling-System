# 家长端情绪周报多孩子切换串孩与空态显示修复（2026-12-21，DOC-140 / TOC-UP-012）

> 任务来源：继续按现有 ToC 任务清单核对，剩余项均外部受阻（见 §五）；按负责人「继续下一项家长端核心流程非安全缺陷审查与最小修复」指令，对 parent-h5 家长端核心流程做范围有限的非安全缺陷审查，选取情绪周报页多孩子切换加载与空态显示缺陷，先复现再最小修复并回归。
> 范围：仅 `frontend/parent-h5/src/pages/report/index.tsx` 与 `frontend/parent-h5/src/test/ReportPage.test.tsx`；无后端/API/schema 变更；全程合成数据、完全 mock `getReport`/认证/Taro 导航，不向真实服务发起请求；未推送、未部署、未发布，未安装/下载软件或依赖、未配置凭据、未接触生产/真实数据。

## 一、缺陷与规格依据

- 规格与既有约定：
  - `design/12_家长端功能详细设计.md` §4.3 情绪周报页：展示当前孩子的情绪周报（概览/情绪分布/建议），要求家长只看统计报告。
  - `design/his/73_家长端Taro跨端迁移_H5架构先行_方案与SPEC.md` AC-2：情绪周报需支持「多孩子切换/概览/情绪分布/无数据态」。
  - `frontend/parent-h5/src/pages/report/index.tsx` 既有 `BUG-P-P06-01` 注释：无绑定孩子时应展示空态，而非停留在永久加载。
- 代码证据（旧实现）：
  1. **切换孩子后迟到响应串孩**：`loadReport(studentUserId)` 无请求归属/序号保护，也没有在切换时清理旧 `report`；旧孩子 `c1` 请求尚未返回时切到 `c2`，若 `c2` 先返回、`c1` 后返回，迟到的 `setReport(c1)` 会覆盖 `c2` 当前周报，使激活的 `c2` 标签下显示 `c1` 的内容。反之，`c1` 迟到失败也会在当前 `c2` 周报上覆盖出旧错误提示。
  2. **切换后新请求失败残留上一个孩子周报**：新请求开始前和失败 `catch` 都未清空 `report`；切到 `c2` 后若 `c2` 加载失败，页面同时渲染错误提示和 `c1` 的旧周报（`{report && !loading}`），造成当前孩子失败态下仍展示另一个孩子的数据。
  3. **无绑定孩子空态不显示（BUG-P-P06-01 未真正生效）**：`loading` 初始为 `true`；`children.length === 0` 时没有任何 `loadReport` 调用把 `loading` 置为 `false`，而空态条件为 `!loading && children.length === 0`，因此无绑定孩子时永远不渲染「暂无绑定孩子」空态卡片（也不显示加载提示，仅剩页头）。
- 均为家长端核心流程的非安全 UI 状态/数据展示正确性缺陷：同一页面切换孩子后必须只展示当前孩子数据；请求失败不得把上一个孩子的数据当作当前孩子展示；无孩子空态应可见。

## 二、修复内容

仅修改 `frontend/parent-h5/src/pages/report/index.tsx`：

- `loading` 初始值改为 `children.length > 0`（`user`/`children` 提前到 hooks 之前计算），无绑定孩子时立即渲染既有空态卡片，不发起 `getReport` 请求。
- 新增 `requestSeqRef = useRef(0)`；`loadReport(studentUserId)` 每次请求递增 `requestSeq`，在开始请求时清空旧 `report`/`error` 并置 `loading=true`；响应/异常/finally 均只在 `requestSeq === requestSeqRef.current` 时更新 `report`、`error`、`loading`，确保切换孩子后的迟到成功/失败都不会覆盖当前孩子状态。
- 新增 `handleSelectChild(child)`：点击当前已选孩子时不重复发起请求；切换孩子时立即清空旧 `report`/`error` 并置 `loading=true`，再更新 `selectedChild`，消除新请求启动前短暂串孩展示。
- 其余周报展示、退出登录、数据授权管理入口与未登录守卫逻辑保持不变。

## 三、测试与证据（隔离副本）

### 3.1 隔离环境与链接/缓存核验

- 使用 `mktemp -d /tmp/mindsafe-parent-report.XXXXXX` 原子创建唯一目录 `/tmp/mindsafe-parent-report.qSVJ83`（解析路径 `/private/tmp/mindsafe-parent-report.qSVJ83`）；复制 `parent-h5` 的 `src/`、`config/` 与配置/锁文件（不含既有 `coverage/`、`dist/`）、`frontend/shared`，`node_modules` 使用 `cp -cR` 克隆；未在原工作区运行测试。
- 核验副本内 **77 个符号链接**：`outside_tmp=0`、`into_original=0`，全部解析到 `/private/tmp/mindsafe-parent-report.qSVJ83` 内。
- 工具输出配置核验：`vitest.config.ts` 使用 `__dirname` 与相对 `../shared/src`；`tsconfig.json` `noEmit: true`；Taro `outputRoot: 'dist'` 为相对路径。红测、绿测、tsc、build 均将 `HOME`、`XDG_CACHE_HOME`、`XDG_CONFIG_HOME`、`XDG_DATA_HOME`、`TMPDIR`、`npm_config_cache`、`npm_config_userconfig` 指向临时副本内新建目录；build 另设 `npm_config_offline=true`。
- **隔离限制**：已对临时副本与链接解析、可控环境变量做核验，但未做 OS 级沙箱/全文件系统审计，不能绝对证明所有外部缓存路径未被触碰；不将本地 mock 测试当作远程联调或上线验证。

### 3.2 红测记录（修复前，临时副本，完全 mock）

执行命令（真实退出码，环境重定向见 3.1）：

```text
./node_modules/.bin/vitest run src/test/ReportPage.test.tsx > red.log 2>&1
RED_RC=1；Test Files 1 failed (1)；Tests 4 failed | 11 passed (15)
```

4 个新用例均直接因旧页目标行为失败：

- `无绑定孩子时展示空态且不发起周报请求`：`ReportPage.test.tsx:158` 找不到 `/暂无绑定孩子/` —— 旧页 `loading` 恒为 `true`、空态卡片不渲染。
- `切换孩子后旧孩子的迟到响应不覆盖当前孩子周报`：先执行 `c2`（小红）返回再执行迟到的 `c1`（小明）返回，`ReportPage.test.tsx:182` 找不到 `小红状态` —— 旧页被迟到 `c1` 周报覆盖为小明内容。
- `切换孩子后新请求失败：显示错误且不残留上一个孩子的周报`：`ReportPage.test.tsx:196` 断言 `42` 不应出现但仍在页面中 —— 旧页在 `c2` 失败后仍保留 `c1` 的旧周报。
- `切换孩子后旧孩子的迟到失败不覆盖当前孩子的周报`：`ReportPage.test.tsx:216` 断言 `旧请求失败` 不应出现但仍出现 —— 旧页迟到失败覆盖当前 `c2` 周报状态。

### 3.3 绿测、类型检查与构建（修复后，同一隔离副本，真实退出码）

修复后首次定向绿测出现 1 个测试自身失败：新空态用例断言 `getReport` 未被调用时发现之前用例的 mock 调用历史未清（`ReportPage.test.tsx` 原 `beforeEach` 未清理 `getReport` 调用计数）；在 `beforeEach` 增加 `vi.mocked(getReport).mockClear()` 后通过，非产品代码问题。随后补充同孩子点击不重复请求与切换时立即进入 loading 的保护，并重新运行全部验证：

```text
# 定向
./node_modules/.bin/vitest run src/test/ReportPage.test.tsx > targeted-green.log 2>&1
TARGETED_RC=0；Test Files 1 passed (1)；Tests 15 passed (15)

# 全量回归
./node_modules/.bin/vitest run > full-green.log 2>&1
VITEST_RC=0；Test Files 28 passed (28)；Tests 254 passed (254)

# 类型检查
./node_modules/.bin/tsc --noEmit > tsc-green.log 2>&1
TSC_RC=0

# 生产构建（npm_config_offline=true）
./node_modules/.bin/taro build --type h5 > build.log 2>&1
BUILD_RC=0（webpack 5.91.0 compiled with 1 warning：既有 entrypoint size 警告）
```

- 新增覆盖：无绑定孩子空态且不发请求；切换孩子后旧成功响应迟到不覆盖当前孩子；切换后新请求失败不残留旧周报；切换后旧失败迟到不覆盖当前孩子；原有 11 个周报加载/展示/切换/空数据/失败/退出/授权入口/未登录守卫测试全部保留通过。
- 从临时副本复制回原工作区的两个文件已用 `cmp` 核对与已测副本一致。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `frontend/parent-h5/src/pages/report/index.tsx` | 周报加载请求序号防串孩、切换/失败清旧数据、无绑定孩子空态可见、同孩子点击不重复请求 |
| `frontend/parent-h5/src/test/ReportPage.test.tsx` | 新增 4 个红→绿回归测试并清理 `getReport` mock 调用历史 |
| `reports/toc-report-child-switch-race-2026-12-21.md` | 本报告 |
| `design/TASK-TRACKER.md`、`design/BEACON.md`、`design/12_家长端功能详细设计.md`、`design/05_系统测试指导.md`、`reports/toc-release-readiness-2026-12-20.md`、`CHANGELOG.md` | 同步 TOC-UP-012 / DOC-140 记录与测试基线 |

## 五、任务清单阻塞（未绕过）

与上一轮相同，ToC 清单剩余项均无外部可执行条件：阿里云真实短信凭证/模板与法务口径（红线 #7）、`ENCRYPTION_ENABLED=false` 加密与迁移决策（红线 #2/#3）、硬件真机 HW-008/009/012/013（无板卡）、远程备份卷 `deploy_dbbackups`、`report/online` 首次注册信任边界设计审批、固件显式 mode 入口（缺 UI/IPC 规格与硬件）、TD-009/TD-010 远程发布验证（本轮禁止推送/部署/发布/接触生产数据）。

## 六、清理

- 临时目录 `/tmp/mindsafe-parent-report.qSVJ83` 由本轮 `mktemp -d` 新建；清理前已核验其内容仅包含本轮创建的副本、日志与重定向缓存目录（`.npmrc`、`cache`、`config`、`data`、`home`、`npm-cache`、`tmp`、`frontend`），实际路径解析为 `/private/tmp/mindsafe-parent-report.qSVJ83`，随后已删除该目录（验证 `TMP_REMOVED`，且无残留 `mindsafe-parent-report.*` 目录）。
- 未主动清理或修改项目既有 `target/`、`dist/`、`coverage/` 或其他预存构建产物；仅新增本报告并按 §四 更新文档记录。`git status` 仅显示本轮源码/文档修改，不能据此证明被忽略产物或外部缓存完全未被写入（见 §3.1 隔离限制）。
