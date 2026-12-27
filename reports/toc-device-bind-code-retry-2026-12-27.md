# 设备配置页 toC 绑定验证码生成失败重试修复（2026-12-27，DOC-172 / TOC-UP-037）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」；审查 parent-h5 设备配置页 toC 家庭模式绑定验证码失败路径，最小修复后按隔离边界先红后绿验证。
> 范围：`frontend/parent-h5/src/pages/device/index.tsx` 与 `src/test/DeviceConfigPage.test.tsx`；无后端/API/schema 变更；未推送、未部署、未发布。

## 一、缺陷与证据（修复前）

- 代码事实：设备配置页进入绑定步骤（`phase==='steps' && step===2`）时由 `useEffect` 自动请求绑定验证码（toC 家庭模式走 `createTocBindCode`；校园模式走 `createBindCode`）。请求失败时仅设置 `bindError('验证码生成失败，请稍后重试')`，页面没有重新触发生成的入口。
- 影响：toC 家庭模式设备绑定依赖该接口一次性下发验证码（设备端无法获取明文，候选 6 位码在页面展示并自动带入）；一旦生成请求因瞬时网络/服务异常失败，用户停留在绑定步骤无法重试，只能退出页面重新进入，阻断设备绑定主流程。
- 既有 `DeviceConfigPage.test.tsx` 只覆盖成功生成/重复提交，未覆盖生成失败后的恢复。

## 二、修复内容

- 新增 `codeRetry` 计数状态与 `codeGenerationFailed` 状态：
  - 验证码生成 `useEffect` 依赖增加 `codeRetry`；开始时清空旧错误/旧码并把 `codeGenerationFailed` 置 false；成功清除失败标记，失败置 true 并保留原错误文案。
  - 失败时展示「重新生成验证码」按钮；点击后隐藏失败提示、递增 `codeRetry` 重新触发 effect 请求。
- 保留 TOC-UP-020 的绑定提交在途锁/按钮禁用、验证码生成取消保护与旧码重置逻辑不变。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-toc-rem-KfXJF3`）

- 隔离边界同 DOC-167（mktemp 新建、realpath 一致非符号链接、77 个符号链接全部内部 0 外指、缓存/临时目录重定向、完全 mock 设备服务与 Taro 路由、无真实网络请求、不触碰原树产物）。
- 红测（修复前）：本项「TOC-UP-037 toC 绑定验证码生成失败后可重试并重新生成」失败（`Unable to find an element with the text: 重新生成验证码`）；前后端红测合并见 DOC-170 记录 `3 failed | 71 passed (74)`。
- 绿测（修复后）：定向 **74 passed**；parent-h5 全量 **28 files / 285 passed** + `tsc --noEmit` 0 + `oxlint src` 0（仅既有 2 条 warning）+ `taro build --type h5` 退出 0（1 条既有体积 warning）+ 覆盖率 Statements 92.43% / Branches 85.56% / Functions 87.55% / Lines 94.88%。
- 限制：jsdom 组件测试 + Taro 构建，未做真实设备扫码/绑定 E2E；真实环境绑定仍受 ESP32-S3 板卡与远程 UAT 条件约束。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `frontend/parent-h5/src/pages/device/index.tsx` | 新增验证码生成失败标记与重试按钮；effect 依赖重试计数并清理旧状态 |
| `frontend/parent-h5/src/test/DeviceConfigPage.test.tsx` | 新增 TOC-UP-037 生成失败后重试成功回归用例 |
| `reports/toc-device-bind-code-retry-2026-12-27.md` | 本报告 |
