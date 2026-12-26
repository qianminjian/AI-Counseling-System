# 家长端 toC 档案页保存/删除并发与过期编辑态修复（2026-12-26，DOC-144 / TOC-UP-016）

> 任务来源：按负责人「整个项目商用准备」指令，继续审查 parent-h5 toC 家庭档案页（`/pages/toc-profiles/index`）核心流程的非安全缺陷并做最小修复（先红后绿）。
> 范围：仅 `frontend/parent-h5/src/pages/toc-profiles/index.tsx` 与 `frontend/parent-h5/src/test/toc.test.tsx`；无后端/API/schema 变更；全程完全 mock `listTocProfiles`/`createTocProfile`/`deleteTocProfile` 等，不向真实服务发请求；未推送、未部署、未发布，未安装/下载软件或依赖，未访问生产/真实数据。

## 一、缺陷与规格依据

- 规格与既有约定：
  - `design/12_家长端功能详细设计.md` 家庭档案（TOC-002）：多孩档案 CRUD + `family_account_id` 数据隔离；既有设计对本页交互要求为列表/新建/编辑/删除与退出。
  - 同系列既有修复（TOC-UP-010/012/013/014）约定：同一时间只应有一个保存/删除在途请求，避免重复副作用与响应乱序；页面切换/刷新时只允许最新请求更新状态。
- 代码证据（旧实现）：
  1. **保存无在途锁**：`handleSave` 未检查是否有在途保存，保存按钮也无 `disabled/loading`。快速双击「添加档案」会并发发起多次 `createTocProfile`（产生重复孩子档案）；快速双击「保存修改」会并发发起多次 `updateTocProfile`。
  2. **删除无在途锁/禁用**：`handleDelete(profileId)` 未做在途去重，双击「删除」会并发发起多次 `deleteTocProfile`（第一次成功后第二次可能返回档案不存在并错误提示）。
  3. **删除正在编辑的档案残留过期编辑态**：点「编辑」进入编辑态后若删除该档案，`editingId`/表单未重置；列表刷新后仍显示「保存修改」，继续保存会更新已删除档案（404/错误）。
  4. **列表加载无请求序号**：`load()` 由挂载、保存成功、删除成功多处触发，多个 `listTocProfiles` 响应可能乱序到达，较早请求迟到返回会用旧列表覆盖较新列表（例如删除后旧列表把已删除档案又显示出来）。
- 均为家长端档案管理核心流程的前端并发/状态正确性缺陷，不涉及认证或后端权限绕过。

## 二、修复内容

仅修改 `frontend/parent-h5/src/pages/toc-profiles/index.tsx`：

- **保存防重入**：新增 `savingRef` 同步在途锁 + `saving` 状态；`handleSave` 入口检查锁（昵称校验在锁外，校验失败不占用在途状态），通过校验后置锁并在 `finally` 释放；保存按钮 `disabled={saving || (!!editingId && deletingId === editingId)}`，防止保存正在删除的档案。
- **删除防重入**：新增 `deletingIdsRef`（按 profileId 去重）+ `deletingId` 展示态；`handleDelete` 入口检查该档案是否在途，在途时忽略重复点击，`finally` 释放；删除进行中的档案显示「删除中...」并屏蔽编辑入口。
- **过期编辑态清理**：删除成功且 `editingId === profileId` 时重置 `editingId` 与昵称/年龄/性别/兴趣表单，界面回到「添加档案」。
- **列表请求序号**：新增 `loadSeqRef`，`load()` 请求前递增序号，仅最新请求允许更新 `profiles` 或写入加载错误，迟到旧响应被丢弃。
- 保留 TOC-UP-015 的显式 `null` 清空语义、既有创建/编辑/删除/退出/导航/成长观察入口与错误提示行为。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-commercial-dCAVLI`）

复用本轮 `mktemp -d` 新建隔离目录：符号链接 116 个全部指向隔离目录内（外指 0）；`HOME`/`XDG_*`/`TMPDIR`/`npm_config_*` 均重定向，`npm_config_offline=true`；未在原树运行测试/构建。隔离限制同 DOC-143（非 OS 级沙箱，不能绝对证明外部缓存零触碰）。

### 3.1 红测（修复前，临时副本，完全 mock）

```text
./node_modules/.bin/vitest run src/test/toc.test.tsx > frontend-toc016-red.log 2>&1
VITEST_RC=1；Test Files 1 failed (1)；Tests 2 failed | 50 passed (52)
- 创建档案保存中重复点击只发起一次请求（TOC-UP-016）：旧页无在途锁，mockCreate 被调用 2 次 → 失败
- 删除档案在途重复点击只发起一次请求，删除正在编辑的档案后退出编辑态（TOC-UP-016）：旧页无删除锁且编辑态残留 → 失败
```

### 3.2 绿测与回归（修复后，同一隔离副本，真实退出码）

```text
# 定向（含新增 3 个 TOC-UP-016 用例：保存去重、删除去重+退出编辑态、迟到旧列表不覆盖）
./node_modules/.bin/vitest run src/test/toc.test.tsx > frontend-toc016-green2.log 2>&1
VITEST_RC=0；Test Files 1 passed (1)；Tests 53 passed (53)

# 全量回归
./node_modules/.bin/vitest run > parent-full-toc016b.log 2>&1
VITEST_RC=0；Test Files 28 passed (28)；Tests 264 passed (264)

# 类型检查 / lint / 构建
./node_modules/.bin/tsc --noEmit          → TSC_RC=0
./node_modules/.bin/oxlint src            → LINT_RC=0（仅既有 warning）
./node_modules/.bin/taro build --type h5  → BUILD_RC=0（webpack 5.91.0 compiled with 1 warning：既有体积提示）
```

- 新增用例覆盖：保存请求在途双击仅发起一次创建；删除请求在途双击仅发起一次删除且删除正在编辑的档案后退出编辑态；保存+删除连续触发三次 `listTocProfiles` 时，第 2 次迟到旧列表返回不覆盖第 3 次空列表结果。
- 既有 261 个 parent-h5 用例全部保持通过；后端未改动（沿用 TOC-UP-015 提交 `105d9a09` 已验证的 2633 测试结果）。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `frontend/parent-h5/src/pages/toc-profiles/index.tsx` | 保存/删除在途锁与禁用态、删除正在编辑档案后退出编辑态、列表加载请求序号 |
| `frontend/parent-h5/src/test/toc.test.tsx` | 新增 3 个并发/迟到响应回归测试 |
| `reports/toc-profile-concurrency-guards-2026-12-26.md` | 本报告 |
| `design/TASK-TRACKER.md`、`design/BEACON.md`、`design/12_家长端功能详细设计.md`、`design/05_系统测试指导.md`、`reports/toc-release-readiness-2026-12-20.md`、`CHANGELOG.md` | 同步 TOC-UP-016 / DOC-144 记录与测试基线 |

## 五、限制与未覆盖

- 未新增删除二次确认弹窗（当前规格未要求，且会改变交互语义；如需与隐私页一致的二次确认需负责人确认后再做）。
- 未验证真实 Taro H5 浏览器点击/滚动性能行为，仅 jsdom 组件测试 + taro 构建通过。
- 商用准备其他阻塞项不变（外部合规/法务/凭据/加密决策/硬件/生产审批/备份恢复演练等，详见商用准备报告）。
