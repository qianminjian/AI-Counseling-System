# parent-h5 toC 设备页解绑在途切换偏好面板误关闭修复（2026-12-27，DOC-171 / TOC-UP-036）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」；审查 parent-h5 toC 设备页异步回调闭包状态，最小修复后按隔离边界先红后绿验证。
> 范围：`frontend/parent-h5/src/pages/toc-devices/index.tsx` 与 `src/test/toc.test.tsx`；无后端/API/schema 变更；未推送、未部署、未发布。

## 一、缺陷与证据（修复前）

- 代码事实：`handleUnbind(deviceCode)` 在 `await tocUnbindDevice(deviceCode)` 成功后读取闭包捕获的 `prefOpen`：
  ```
  if (prefOpen === deviceCode) { 清空偏好面板/提示/加载态/保存状态 }
  ```
- 并发/异步场景：用户展开设备 A 的偏好面板，点击解绑 A（请求在途），在响应返回前点击设备 B 的「偏好」展开 B 面板；解绑 A 完成时闭包 `prefOpen` 仍为 A，于是误关闭已切换到 B 的偏好面板并重置状态（B 的偏好内容消失，用户需重新展开）。
- 与 TOC-UP-024（解绑当前展开面板设备应关闭面板）不同，此场景是**解绑的是旧设备，当前展开的是另一设备**，不应关闭。
- 既有 TOC-UP-024 测试只覆盖同一设备展开后解绑的关闭行为。

## 二、修复内容

- `toc-devices` 新增 `prefOpenRef` 同步记录最新展开设备：
  - `togglePref` 使用 `prefOpenRef.current` 判断展开/收起并同步写入 ref；
  - `handleUnbind` 成功后仅当 `prefOpenRef.current === deviceCode` 才关闭面板/清空提示/复位状态/递增请求序号；
  - 渲染仍使用 `prefOpen` 状态，其余偏好加载/保存串行化逻辑不变。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-toc-rem-KfXJF3`）

- 隔离边界同 DOC-167（mktemp 新建、realpath 一致非符号链接、77 个符号链接全部内部 0 外指、缓存/临时目录重定向、完全 mock 服务与 Taro、无真实网络请求、不触碰原树产物）。
- 红测（修复前）：本项「TOC-UP-036 解绑在途时切换打开其他设备偏好，解绑完成不误关闭新面板」失败（解绑 A 完成后 B 面板的「音量（0-100）：80」消失）；前后端红测合并见 DOC-170 记录 `3 failed | 71 passed (74)`。
- 绿测（修复后）：定向 **74 passed**；parent-h5 全量 **28 files / 285 passed** + `tsc --noEmit` 0 + `oxlint src` 0（仅既有 2 条 warning）+ `taro build --type h5` 退出 0（1 条既有体积 warning）+ 覆盖率 Statements 92.43% / Branches 85.56% / Functions 87.55% / Lines 94.88%。
- 限制：jsdom 组件测试 + Taro 构建，未做真实浏览器 E2E；未覆盖后端偏好写入与解绑并发（另见限制说明，本轮未改后端）。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `frontend/parent-h5/src/pages/toc-devices/index.tsx` | 新增 `prefOpenRef`，解绑完成仅关闭仍展开的对应设备面板 |
| `frontend/parent-h5/src/test/toc.test.tsx` | 新增 TOC-UP-036 解绑在途切换其他设备偏好回归用例 |
| `reports/toc-devices-unbind-pref-race-2026-12-27.md` | 本报告 |
