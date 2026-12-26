# 家长端 toC 设备页解绑并发与列表刷新竞态修复（2026-12-26，DOC-148 / TOC-017）

> 任务来源：按负责人「整个项目商用准备」指令，继续审查 parent-h5 toC 家庭设备页（`/pages/toc-devices/index`）核心流程非安全缺陷并做最小修复（先红后绿）。
> 范围：仅 `frontend/parent-h5/src/pages/toc-devices/index.tsx` 与 `frontend/parent-h5/src/test/toc.test.tsx`；无后端/API/schema 变更；完全 mock `listTocDevices`/`tocUnbindDevice` 等，不向真实服务发请求；未推送、未部署、未发布，未安装/下载依赖，未访问生产/真实数据。

## 一、缺陷与证据（修复前）

- 规格与既有约定：`design/12_家长端功能详细设计.md` 设备绑定（TOC-003）：设备列表/解绑/绑定入口，绑定/解绑校验家庭归属；TOC-UP-010（DOC-138）已对偏好面板做竞态/保存串行化保护，但解绑与设备列表刷新未覆盖。
- 代码证据：
  1. `pages/toc-devices/index.tsx` 旧 `handleUnbind` 仅 `try { await tocUnbindDevice; void load() } catch { setError }`，无在途锁/禁用：快速双击「解绑」会并发发起多次解绑请求，后返回失败可能覆盖成功状态提示错误。
  2. 旧 `load()` 无请求序号：挂载、解绑成功、多次解绑等触发的 `listTocDevices` 响应若乱序到达，迟到旧列表会覆盖较新列表（例如解绑后设备已移除的列表被旧响应重新写回）。
  3. 解绑入口无解绑中状态；错误提示在重试时未先清空（旧错误可能残留到下一次请求）。
- 属家长端设备管理非安全前端并发/状态正确性缺陷，不涉及后端认证/权限绕过。

## 二、修复内容

仅修改 `frontend/parent-h5/src/pages/toc-devices/index.tsx`：

- 新增 `unbindingCodesRef`（按 deviceCode 在途去重）+ `unbindingCode` 展示态：`handleUnbind` 入口检查该设备是否在途，在途忽略重复点击；进入时 `setError('')`，成功 `void load()`，`finally` 释放锁与解绑中状态；解绑按钮在途显示「解绑中...」并屏蔽重复点击。
- 新增 `loadSeqRef` 请求序号：`load()` 响应仅在最新序号时更新 `devices`/错误，迟到旧响应丢弃。
- 保留既有偏好面板（TOC-UP-010）所有逻辑、绑定入口校验与导航行为不变。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-commercial-dCAVLI`）

隔离边界同 DOC-143/144：本轮 mktemp 新建，116 符号链接全部指向隔离目录内（外指 0），`HOME`/`XDG_*`/`TMPDIR`/`npm_config_*` 重定向、离线；非 OS 级沙箱，不绝对证明外部缓存零触碰。

```text
# 红测（修复前）
./node_modules/.bin/vitest run src/test/toc.test.tsx > frontend-toc017-red.log 2>&1
VITEST_RC=1；Tests 2 failed | 53 passed (55)
- 解绑设备在途重复点击只发起一次请求（TOC-UP-017）：旧页无解绑锁，mockUnbind 被调用 2 次 → 失败
- 设备列表刷新：迟到旧响应不覆盖较新结果（TOC-UP-017）：旧页无请求序号，迟到旧列表覆盖空列表 → 失败

# 绿测/回归（修复后）
./node_modules/.bin/vitest run src/test/toc.test.tsx → 55 passed (55)
./node_modules/.bin/vitest run                         → Test Files 28 passed (28) / Tests 266 passed (266)
./node_modules/.bin/tsc --noEmit                       → 0
./node_modules/.bin/oxlint src                         → 0（仅既有 warning）
./node_modules/.bin/taro build --type h5               → 0（webpack 5.91.0 compiled with 1 既有体积 warning）
```

- 既有 264 个 parent-h5 用例全部保持通过；后端沿用已通过的 2633 测试结果（本轮未改后端）。
- 新增用例覆盖：解绑请求在途双击仅发起一次；两次解绑触发三次 `listTocDevices` 时第 2 次迟到旧列表不覆盖第 3 次空列表结果。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `frontend/parent-h5/src/pages/toc-devices/index.tsx` | 解绑在途锁/解绑中状态/清旧错误；设备列表加载请求序号 |
| `frontend/parent-h5/src/test/toc.test.tsx` | 新增解绑去重与迟到旧列表不覆盖 2 个回归测试 |
| `reports/toc-device-unbind-concurrency-2026-12-26.md` | 本报告 |
| `design/12_家长端功能详细设计.md`、`design/05_系统测试指导.md`、`design/TASK-TRACKER.md`、`design/BEACON.md`、`reports/toc-release-readiness-2026-12-20.md`、`reports/commercial-readiness-2026-12-26.md`、`CHANGELOG.md` | 同步 TOC-UP-017 / DOC-148 记录与基线数字（parent-h5 266、四端 1527） |

## 五、限制

- 未新增解绑二次确认弹窗（维持既有交互；如需二次确认需产品/负责人确认后再做）。
- 未验证真实设备解绑与后端联调（本轮 mock 隔离）；商用外部阻塞项不变。
