# 家长端 toC 隐私控制页删除并发与取消防重入修复（2026-12-26，DOC-150 / TOC-UP-018）

> 任务来源：负责人「/doing 核对与归档」后「将 2c 的方向，全面推进商用发布的目标」；继续审查 parent-h5 toC 隐私控制页（`/toc/privacy`）非安全缺陷并做最小修复（先红后绿）。
> 范围：仅 `frontend/parent-h5/src/pages/toc-privacy/index.tsx` 与 `frontend/parent-h5/src/test/toc.test.tsx`；无后端/API/schema 变更；完全 mock `deleteTocPrivacyData`/会话清理/Taro 导航，不向真实服务发请求；未推送、未部署、未发布，未安装/下载依赖，未访问生产/真实数据。

## 一、缺陷与证据（修复前）

- 规格与既有约定：`design/12` 隐私控制（TOC-007）删除全部家庭数据不可逆、需二次确认；TOC-UP-011（DOC-139）已明确删除成功清本地会话跳登录、失败不误报成功；删除接口带 `X-Confirm: CONFIRM`，重复提交可能造成第二次 4xx/错误态覆盖成功结果。
- 代码证据：`pages/toc-privacy/index.tsx` 旧 `handleDelete` 仅用 React `deleting` 状态展示 loading，未在函数入口用同步 ref 锁阻止重入；`删除全部数据`确认按钮/取消按钮在删除请求在途时仍可点击。快速双击「确认删除」会并发发起多次不可逆删除请求；请求在途点击「取消」会关闭确认区（若随后请求失败，确认流程被关闭/状态混乱）。

## 二、修复内容

仅修改 `frontend/parent-h5/src/pages/toc-privacy/index.tsx`：

- 新增 `deletingRef` 同步在途锁：`handleDelete` 入口检查，在途忽略重复调用；请求失败分支与成功分支均释放锁并复位 `deleting`（保留既有错误提示、成功清空清单/本地会话/跳转登录、失败不误报成功等全部行为）。
- 删除在途时「取消」「确认删除」按钮增加 `disabled={deleting}` 并以 `deleting` 守卫取消点击，避免在途取消关闭确认区或重复确认；保留原 `loading={deleting}` 视觉状态。
- 保留 TOC-UP-011 的 `clearTocSession` 异常告警/重试与导航失败重试逻辑不变。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-toc-drive-fIaQgk`）

- 本轮以 `mktemp -d /private/tmp/mindsafe-toc-drive-XXXXXX` 新建隔离目录，复制 `parent-h5` 源码（排除 `node_modules`/`dist`/`coverage`/`.swc`/`.env*`）+ `frontend/shared` + `cp -cR` 克隆 `node_modules`；核验 77 个符号链接全部指向隔离目录内（外指 0）；`HOME`/`XDG_*`/`TMPDIR`/`npm_config_*` 重定向并 `npm_config_offline=true`；非 OS 级沙箱，不绝对证明外部缓存零触碰。
- 红测（修复前，`src/test/toc.test.tsx`）：`VITEST_RC=1；Tests 1 failed | 55 passed (56)` —— 新增用例「删除在途：重复点击确认只发起一次请求，删除中不可取消（TOC-UP-018）」因旧页无锁/取消可点失败。
- 绿测（修复后，同一隔离副本）：目标文件 `src/test/toc.test.tsx` **56 passed (56)**；三项 ToC 修复（TOC-UP-018/019/020）全部完成后全量 `vitest run` **28 文件 / 269 测试通过**、`tsc --noEmit` 0、`oxlint src` 0（仅既有 warning）、`taro build --type h5` 退出 0（webpack 5.91.0 compiled with 1 既有体积 warning）。
- 新增用例覆盖：删除请求挂起时连续点击确认仅调用一次删除接口；在途点击取消不关闭确认区；最终正常完成删除并显示不可恢复提示。
- 隔离目录清理：清理前复核为真实目录（非符号链接）、内容仅本轮副本/日志/缓存（约 535M）、77 个符号链接全部内部；已删除并确认 ABSENT。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `frontend/parent-h5/src/pages/toc-privacy/index.tsx` | 删除在途同步锁；在途禁用取消/确认按钮与取消守卫 |
| `frontend/parent-h5/src/test/toc.test.tsx` | 新增删除在途重复提交/取消防重入测试 |
| `reports/toc-privacy-delete-concurrency-2026-12-26.md` | 本报告 |
| `design/12_家长端功能详细设计.md`、`design/05_系统测试指导.md`、`design/TASK-TRACKER.md`、`design/BEACON.md`、`CHANGELOG.md` 等 | 同步 TOC-UP-018 / DOC-150 记录与基线 |

## 五、限制

- 未验证真实后端删除与真实 Taro 浏览器双击行为，仅 jsdom 组件测试 + Taro 构建通过。
- H5 存储静默清理失败不可检测等既有笔记限制不变；外部发布门禁不变（见 `reports/toc-commercial-release-push-2026-12-26.md`）。
