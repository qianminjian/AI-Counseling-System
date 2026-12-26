# 家长端 toC 设备绑定提交并发与验证码竞态修复（2026-12-26，DOC-152 / TOC-UP-020）

> 任务来源：负责人「将 2c 的方向，全面推进商用发布的目标」；审查 parent-h5 设备配置页（`/p/:v/:deviceCode`）toC 绑定提交与验证码加载流程的非安全缺陷并最小修复（先红后绿）。
> 范围：仅 `frontend/parent-h5/src/pages/device/index.tsx` 与 `frontend/parent-h5/src/test/DeviceConfigPage.test.tsx`；无后端/API/schema 变更；完全 mock 设备服务与 Taro 路由，不向真实服务发请求；未推送、未部署、未发布。

## 一、缺陷与证据（修复前）

- 规格：`design/08` §六 / `design/12` TOC-003：扫码入口页执行设备绑定（toC 家庭模式走 `/toc/devices/{code}/bind-code` 与家庭绑定提交；校园模式走归属 + 6 位验证码绑定），进入绑定步骤自动生成验证码回显并带入。
- 代码证据：
  1. `pages/device/index.tsx` 旧 `handleBind` 无在途锁/按钮禁用（`confirm` 按钮仅 `onClick`），快速双击「确认绑定」会并发发起多次 `tocBindDevice`/`bindDevice`（可能导致重复绑定请求及第二次失败覆盖成功态）；重试提交前未清空旧 `bindError`。
  2. 绑定步骤验证码生成 `useEffect` 无取消标记/清理函数：`createTocBindCode`/`createBindCode` 迟到响应在卸载或步骤切换后仍会写入 `bindCode`/`code`/`bindError`；切换步骤重入时未清空旧验证码输入 `code`，可能显示旧码。
- 属家长端设备绑定非安全前端并发/状态正确性缺陷。

## 二、修复内容

仅修改 `frontend/parent-h5/src/pages/device/index.tsx`：

- 新增 `bindingRef` 同步在途锁 + `binding` 状态：`handleBind` 入口检查锁并先清空旧错误（表单校验仍在锁外，校验失败不占用在途状态）；toC/校园两条分支共用锁，成功 `setStep(3)`，失败保留原错误提示，`finally` 释放锁与状态。
- 「确认绑定」按钮增加 `loading={binding}` 与 `disabled={binding}`。
- 验证码生成 effect 增加 `cancelled` 标记与 cleanup：卸载/步骤依赖变化后忽略迟到响应/错误；重入绑定步骤时同时 `setCode('')` 清空旧验证码输入（保留「验证码生成失败，请稍后重试」提示）。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-toc-drive-fIaQgk`）

- 隔离边界同 DOC-150（mktemp 新建、77 符号链接内部、外指 0、环境重定向离线；非 OS 级沙箱）。
- 红测（修复前，`src/test/DeviceConfigPage.test.tsx`）：`VITEST_RC=1；Tests 1 failed | 10 passed (11)` —— 新增用例「toC 绑定提交在途重复点击只发起一次请求（TOC-UP-020）」旧页并发调用 `tocBindDevice` 2 次失败。
- 绿测（修复后）：目标文件 **11 passed (11)**；三件 ToC 修复全部完成后全量 **28 文件 / 269 测试** + `tsc --noEmit` + `oxlint src` + `taro build --type h5` 全绿（同 DOC-150）。
- 覆盖：toC 家庭模式挂起 `tocBindDevice` 时连点确认只调用 1 次，随后正常进入「设备绑定成功！」；既有校园模式绑定/空表单校验/自动验证码/步骤推进用例全部保持通过。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `frontend/parent-h5/src/pages/device/index.tsx` | 绑定提交在途锁/按钮禁用/清旧错误；验证码生成 effect 取消保护与旧码重置 |
| `frontend/parent-h5/src/test/DeviceConfigPage.test.tsx` | 新增 toC 绑定重复提交回归测试 |
| `reports/toc-device-bind-concurrency-2026-12-26.md` | 本报告 |
| `design/08_系统功能概要设计.md`、`design/12`、`design/05`、`design/TASK-TRACKER.md`、`design/BEACON.md`、`CHANGELOG.md` 等 | 同步 TOC-UP-020 / DOC-152 记录与基线 |

## 五、限制

- 未验证真实设备绑定/真实二维码扫码页面，仅 jsdom 组件测试 + Taro 构建通过；真机/远程 UAT 待外部条件复测。
