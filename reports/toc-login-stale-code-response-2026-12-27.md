# parent-h5 toC 登录页迟到验证码响应与手机号切换状态修复（2026-12-27，DOC-185 / TOC-UP-045）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」；审查 parent-h5 toC 登录页发送验证码异步回调与手机号变更状态，按隔离边界先红后绿修复。
> 范围：`frontend/parent-h5/src/pages/toc-login/index.tsx` 与 `src/test/toc.test.tsx`；无后端/API/schema 变更；修复阶段未推送/部署（2026-12-27 负责人批准后已随 OPS-REL-002 推送并部署生产，见 DOC-186 `reports/production-deploy-toc-fixes-2026-12-27.md`）。

## 一、缺陷与证据（修复前）

1. **发送验证码在途修改手机号 → 旧号码响应污染新表单**：`handleSendCode` 成功后无条件 `setEchoCode(result.code)` 并启动 60s 倒计时；请求在途时用户把手机号从 A 改为 B，A 的迟到响应回来后页面显示 A 的「演示环境验证码」并让 B 的「获取验证码」按钮被 60s 倒计时禁用（后端冷却实际按 A 记录，B 并未发送验证码）。
2. **验证码回显后修改手机号 → 旧回显与倒计时残留**：成功获取 A 的验证码后修改手机号为 B，页面仍展示 A 的演示验证码与剩余倒计时，误导用户用旧码登录 B、且 60s 内无法为 B 重新获取。
3. **页面卸载后迟到响应启动定时器**：卸载时 cleanup 只清理已存在的 interval；若请求在卸载后才 resolve，回调仍创建新的 60s `setInterval` 并对已卸载组件 setState（定时器无意义存活 60s）。

## 二、修复内容

- 新增 `mountedRef` 与 `latestPhoneRef`（输入事件同步更新最新手机号）。
- `handlePhoneInput`：手机号实际变化时更新状态并清空旧回显验证码、清理倒计时定时器并置 `cooldown=0`，允许立即为新号码获取验证码。
- `handleSendCode`：提交前记录 `requestedPhone`；响应/异常回来时仅当「仍挂载且当前手机号与请求手机号一致」才更新回显、启动倒计时或展示错误；过期响应直接忽略（`finally` 仍重置在途标记并仅在挂载时复位按钮 loading）。
- 卸载 cleanup：置 `mountedRef=false`、清理并置空 `cooldownTimerRef`。
- 其余在途锁、校验、登录/注册共享锁逻辑不变。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-local-eJuI4Y`，离线）

- 隔离边界：mktemp 新建、`pwd -P` 一致、非符号链接、0 外指符号链接（77 个符号链接全部指向副本内）；`node_modules` 以 APFS clone 复制到副本；`HOME/TMPDIR/XDG_CACHE_HOME/npm_config_cache` 重定向；原树 `dist/coverage` 未触碰。
- **红测（修复前，`toc.test.tsx`）**：`Test Files 1 failed；Tests 3 failed | 64 passed (67)`：
  - 「TOC-UP-045 发送验证码在途修改手机号：旧手机号迟到响应不回显验证码也不启动倒计时」失败；
  - 「TOC-UP-045 验证码回显后修改手机号：清空旧验证码回显与倒计时，可立即为新手机号获取」失败；
  - 「TOC-UP-045 页面卸载后迟到的验证码响应不再启动倒计时」失败（fake timers 计时器数 1 ≠ 0）。
- **绿测（修复后）**：
  - 定向 `toc.test.tsx` + `TocLoginPage.test.tsx` = **2 files / 78 passed（其中 toc.test.tsx 67）**；
  - parent-h5 全量 **28 files / 290 passed**；
  - `tsc --noEmit` 退出 0；`oxlint src` 退出 0（仅既有 2 条 warning：`report/index.tsx:38`、`device/index.tsx:105`）；`taro build --type h5` 退出 0（1 条既有 entrypoint 体积 warning）；
  - `vitest run --coverage` 四维度 **Statements 92.55% / Branches 85.65% / Functions 87.71% / Lines 95.04%**（均 ≥80%）。
- 四端前端合计 **1553 tests**（admin 64 / parent-h5 290 / student 978 / teacher 221；本轮仅改 parent-h5，其他三端沿用历史计数未重跑）。
- 清理：隔离副本删除确认 **ABSENT**。

## 四、限制

- jsdom 组件测试 + Taro 构建，未做真实浏览器 E2E。
- 手机号切换回原号码立即重发时，前端不再倒计时但后端 60s 冷却仍生效，用户会收到后端「发送过于频繁，请 60 秒后再试」提示（冷却以后端为准，不使用户界面绕过限流）。

## 五、变更文件

| 文件 | 变更 |
|---|---|
| `frontend/parent-h5/src/pages/toc-login/index.tsx` | 挂载/最新手机号 ref；手机号变更清理回显与倒计时；发送验证码过期响应忽略；卸载清理定时器 |
| `frontend/parent-h5/src/test/toc.test.tsx` | 新增 TOC-UP-045 三条回归用例 |
| `reports/toc-login-stale-code-response-2026-12-27.md` | 本报告 |
