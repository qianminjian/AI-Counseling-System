# parent-h5 同意管理撤回在途防重入与登录/注册提交防重修复（2026-12-27，DOC-188 / TOC-UP-046/047）

> 任务来源：负责人「继续推进商用准备可本地完成项」（P1-5 持续本地代码审查修复）。继前几轮修复 toC 各页面异步状态/并发问题后，审查 parent-h5 剩余校园家长端页面 `consent`（同意管理）与 `verify`（登录/注册）。
> 范围：仅修改 `frontend/parent-h5/src/pages/consent/index.tsx`、`src/pages/verify/index.tsx` 及对应测试；无后端/API/schema 变更；未推送/部署/发布。

## 一、缺陷与证据（修复前）

### TOC-UP-046：同意管理页撤回操作在途可重入/可取消/可切换孩子

- `pages/consent/index.tsx` 的 `handleWithdraw` 仅依赖 `loading` 状态禁用按钮，**无同步在途锁**：`setLoading(true)` 状态更新为异步，快速双击「确认撤回」可在同一事件循环内并发发起两次 `withdrawConsent`（不可逆操作；后端虽按状态幂等顺序执行，但并发下可能写入重复 `consent_withdrawal` 留痕）。
- 「取消」按钮在撤回中未禁用：处理中可以点击取消关闭确认区；若随后请求失败，`setResult` 仍展示失败但确认区已消失，行为不一致。
- 撤回请求在途时仍可点击「选择孩子」切换到另一个孩子：切换会重置 `confirming` 并更新 `selectedChild`，与在途撤回的目标孩子错位（结果页直接覆盖，且会触发新孩子的授权状态查询）。
- **红测**：`ConsentPage.test.tsx` 新增用例「TOC-UP-046 撤回在途重复点击确认只发起一次请求；撤回中不可取消且不可切换孩子」→ `withdrawConsent` 被调用 **2 次**（`expected "vi.fn()" to be called 1 times, but got 2 times`）。

### TOC-UP-047：登录/注册页提交无同步在途锁（且提交按钮同时挂 `onClick` 与 `formType="submit"`）

- `pages/verify/index.tsx` 的 `<Form onSubmit={handleSubmit}>` 内提交 `<Button formType="submit" onClick={() => handleSubmit()}>` 同时绑定两个提交入口；`handleSubmit` 仅用 `loading` 状态禁用按钮、无 ref 同步锁，快速双击（或真实浏览器中一次点击同时触发 click 与 form submit）可并发发起两次 `parentLogin`/`parentRegister`。
- **红测**：`VerifyPage.test.tsx` 新增用例「TOC-UP-047 登录请求在途时重复点击提交按钮只发起一次请求」→ `parentLogin` 被调用 **2 次**。注：jsdom 下「单次点击只发一次」用例通过（Taro web component 未模拟原生 form submit），但 ref 防重入可同时覆盖两种触发路径。

## 二、修复内容

1. **`pages/consent/index.tsx`（TOC-UP-046）**
   - 新增 `withdrawingRef` 同步在途锁：`handleWithdraw` 入口检查并置位、`finally` 复位，防止快速双击重复发起不可逆撤回请求；
   - `handleSelectChild` 在撤回在途时直接忽略（并给孩子按钮加 `disabled={loading}`），防止切换孩子与在途撤回目标错位；
   - 「取消」按钮加 `disabled={loading}` 且点击处理器再判 `withdrawingRef.current`，撤回中不可关闭确认区。
2. **`pages/verify/index.tsx`（TOC-UP-047）**
   - 新增 `submittingRef` 同步在途锁：`handleSubmit` 校验通过后置位、`finally` 复位；`handleSubmit` 入口检查在途直接返回，覆盖 `onClick` 与 `onSubmit` 两条触发路径及快速双击。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-parent-PVHxFl`）

- 隔离边界：`mktemp` 新建、`realpath` 一致、非符号链接；`node_modules` 以 APFS clone 复制（77 个符号链接全部相对且指向副本内，外指 0）；`HOME`/`TMPDIR`/`XDG_CACHE_HOME`/`XDG_CONFIG_HOME`/`XDG_DATA_HOME`/`npm_config_cache`/`npm_config_userconfig` 重定向到副本；`npm_config_offline=true`；原树 `dist`/`coverage` 未触碰（mtime 与 `index.html` md5 前后一致）。
- **红测**（修复前）：`VerifyPage.test.tsx` + `ConsentPage.test.tsx` → **2 failed | 35 passed (37)**（均为「被调用 2 次」断言失败）。
- **绿测**（修复后）：
  - 定向：`VerifyPage.test.tsx` + `ConsentPage.test.tsx` → **2 files / 37 passed**；
  - parent-h5 全量：**28 files / 293 passed**（比上轮 290 增加 3 条新回归用例）；
  - `tsc --noEmit` 退出 0；`oxlint src` 退出 0（仅既有 2 条 warning：`report/index.tsx:38`、`device/index.tsx:105`）；`npm run build`（`taro build --type h5`）退出 0（1 条既有体积 warning）；
  - `vitest run --coverage` 四维度 **Statements 92.75% / Branches 85.81% / Functions 88.15% / Lines 95.20%**（均 ≥80%）。
- 四端前端合计 **1556 tests**（admin 64 / parent-h5 293 / student 978 / teacher 221；本轮仅改 parent-h5，其他三端沿用历史计数未重跑）。
- 清理：隔离目录删除确认 **ABSENT**。

## 四、限制

- jsdom 组件测试 + Taro 构建，未做真实浏览器 E2E（Taro web component 的原生 form submit 行为在 jsdom 未完全模拟；`submittingRef` 对两条触发路径均生效）。
- 后端未改；并发撤回的后端幂等性未在本轮新增测试（`ConsentWithdrawalService` 顺序幂等已由单测/IT 覆盖；本轮只修复前端重复发起）。
- `design/12` 中登录页 `verify` 原有 2 条 lint warning 为既有问题，本轮未处理。

## 五、变更文件

| 文件 | 变更 |
|---|---|
| `frontend/parent-h5/src/pages/consent/index.tsx` | 撤回在途 `withdrawingRef` 防重入；撤回中禁止取消与切换孩子 |
| `frontend/parent-h5/src/pages/verify/index.tsx` | 提交在途 `submittingRef` 防重入（覆盖 `onClick` 与 form `onSubmit`） |
| `frontend/parent-h5/src/test/ConsentPage.test.tsx` | 新增 TOC-UP-046 回归用例 |
| `frontend/parent-h5/src/test/VerifyPage.test.tsx` | 新增 TOC-UP-047 回归用例（2 条） |
| `reports/parent-h5-consent-verify-submit-race-2026-12-27.md` | 本报告 |
| `CHANGELOG.md`、`design/BEACON.md`、`design/TASK-TRACKER.md`、`design/05_系统测试指导.md`、`design/12_家长端功能详细设计.md`、`reports/commercial-readiness-2026-12-26.md`、`reports/toc-commercial-release-push-2026-12-26.md` | 同步 TOC-UP-046/047、DOC-188 记录 |
