# 家长端 toC 成长观察页切换孩子请求竞态修复（2026-12-26，DOC-151 / TOC-UP-019）

> 任务来源：负责人「将 2c 的方向，全面推进商用发布的目标」；继续审查 parent-h5 toC 成长观察页（`/toc/assessment?profileId=...`）非安全缺陷并最小修复（先红后绿）。
> 范围：仅 `frontend/parent-h5/src/pages/toc-assessment/index.tsx` 与 `frontend/parent-h5/src/test/TocAssessmentPage.test.tsx`；无后端/API/schema 变更；完全 mock `getTocAssessment`/`getTocAssessmentWeekly`/路由/Taro 导航，不向真实服务发请求；未推送、未部署、未发布。

## 一、缺陷与证据（修复前）

- 规格：`design/12` 成长观察页按 `profileId` 归属家庭档案加载成长观察与周报（摘要级、无原文）；多孩子/路由参数切换时页面状态应只属于当前孩子。
- 代码证据：`pages/toc-assessment/index.tsx` 旧 `load()` 无请求序号/卸载保护：
  1. `profileId` 变化（路由参数切换/页面复用）触发新请求时，旧请求的 `getTocAssessment`/`getTocAssessmentWeekly` 迟到响应仍会 `setData`/`setWeeklyReport`/`setWeeklyUnavailable(true)`，覆盖新孩子的成长观察/周报或错误提示；
  2. 旧请求 `finally` 中 `setLoading(false)` 可能提前结束新请求加载态；
  3. 缺少 `profileId` 时只设置错误，不清理之前孩子的旧数据；组件卸载后迟到响应仍尝试更新状态。
- 属家长端成长观察页非安全前端请求竞态缺陷。

## 二、修复内容

仅修改 `frontend/parent-h5/src/pages/toc-assessment/index.tsx`：

- 新增 `loadSeqRef` 请求序号：每次 `load()` 递增序号；仅当前最新请求可以更新 `data`/`weeklyReport`/`weeklyUnavailable`/`error`/`loading`；周报局部失败回调也校验序号。
- 缺少 `profileId` 时清空 `data`/`weeklyReport` 并显示「缺少孩子档案信息」。
- 新增卸载 cleanup：`loadSeqRef.current += 1`，丢弃卸载后迟到响应。
- 保留既有基础成长观察/趋势/周报渲染、周报局部降级与返回导航行为不变。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-toc-drive-fIaQgk`）

- 隔离边界同 DOC-150（mktemp 新建、77 符号链接内部、外指 0、环境重定向离线；非 OS 级沙箱）。
- 红测（修复前，`src/test/TocAssessmentPage.test.tsx`）：`VITEST_RC=1；Tests 1 failed | 5 passed (6)` —— 新增用例「切换孩子后迟到旧请求响应不覆盖新孩子数据（TOC-UP-019）」因旧响应覆盖新孩子失败（`beforeEach` 重置 `useRouter` mock 防跨用例污染）。
- 绿测（修复后）：目标文件 **6 passed (6)**；三件 ToC 修复全部完成后全量 **28 文件 / 269 测试** + `tsc --noEmit` + `oxlint src` + `taro build --type h5` 全绿（同 DOC-150 日志）。
- 覆盖：路由从 `p1` 切到 `p2` 后挂起旧请求，再返回旧孩子数据，页面保持新孩子「小红」不显示旧「小明」。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `frontend/parent-h5/src/pages/toc-assessment/index.tsx` | 加载请求序号、周报失败/加载态/错误按序号保护、无 profileId 清旧数据、卸载失效 |
| `frontend/parent-h5/src/test/TocAssessmentPage.test.tsx` | 新增切换孩子迟到旧请求不覆盖测试；beforeEach 重置 useRouter mock |
| `reports/toc-assessment-route-race-2026-12-26.md` | 本报告 |
| `design/12`、`design/05`、`design/TASK-TRACKER.md`、`design/BEACON.md`、`CHANGELOG.md` 等 | 同步 TOC-UP-019 / DOC-151 记录与基线 |

## 五、限制

- 未验证真实后端评估接口/真实 Taro 路由复用场景，仅 jsdom 组件测试 + Taro 构建通过；真实设备/远程 UAT 待外部条件复测。
