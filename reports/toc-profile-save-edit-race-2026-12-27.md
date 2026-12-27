# parent-h5 toC 档案页保存在途切换编辑态误清空修复（2026-12-27，DOC-182 / TOC-UP-042）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」；审查 parent-h5 toC 档案页保存/删除异步回调与表单状态，按隔离边界先红后绿修复。
> 范围：`frontend/parent-h5/src/pages/toc-profiles/index.tsx` 与 `src/test/toc.test.tsx`；无后端/API/schema 变更；未推送、未部署、未发布。

## 一、缺陷与证据（修复前）

1. **保存完成误清空新编辑态**：`handleSave` 在 `await updateTocProfile/createTocProfile` 成功后无条件清空昵称/年龄/性别/兴趣与 `editingId`；保存请求在途时用户点击编辑另一档案 B（`handleEdit` 未被阻止），保存 A 成功返回后会把已切换到 B 的表单清空，用户输入丢失并退出编辑态。与 TOC-UP-035 删除在途切换编辑态同类但发生在保存路径。
2. **保存与删除同一档案竞态**：保存按钮在删除进行中已禁用，但删除按钮在保存进行中未禁用/未拦截；用户在保存 A 在途时点击删除 A，会并发发起 DELETE，可能与 PUT 结果交错（删除后保存报错覆盖/或保存完成后删除）产生不一致状态与误导错误。

## 二、修复内容

- `handleSave` 提交前记录 `editingAtSubmit = editingIdRef.current`；成功后仅当 `editingIdRef.current === editingAtSubmit` 时才清空表单/退出编辑态，否则保留用户新的编辑/新建状态（仍调用 `load()` 刷新列表）。
- `handleDelete` 入口新增：`if (savingRef.current && editingIdRef.current === profileId) return`，保存当前编辑档案在途时忽略其删除点击；其他档案删除不受影响。
- 其余在途锁、删除中状态、列表请求序号与校验逻辑不变。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-local-7wbgmA`）

- 隔离边界：mktemp 新建、realpath 一致非符号链接；node_modules 与 `~/.m2` 克隆到副本（77 内部符号链接，外指 0）；`npm_config_cache/XDG_CACHE_HOME/TMPDIR` 重定向；离线执行；原树产物未触碰。
- 红测（修复前，`toc.test.tsx`）：`Test Files 1 failed；Tests 2 failed | 62 passed (64)`：
  - 「TOC-UP-042 保存在途切换到编辑其他档案，保存完成不误清空新编辑态」失败（保存完成后 `保存修改`/小红编辑态被清空）；
  - 「TOC-UP-042 保存正在编辑的档案在途时点击其删除按钮不发起删除」失败（`mockDelete` 被调用 1 次）。
- 绿测（修复后）：定向 `toc.test.tsx` **64 passed**；parent-h5 全量 **28 files / 287 passed**；`tsc --noEmit` 退出 0；`oxlint src` 退出 0（仅既有 2 条 warning：`report/index.tsx:38`、`device/index.tsx:105`）；`taro build --type h5` 退出 0（1 条既有 entrypoint 体积 warning）；`vitest run --coverage` 四维度 **Statements 92.46% / Branches 85.69% / Functions 87.55% / Lines 94.90%**（均 ≥80%）。
- 四端前端合计 **1550 tests**（admin 64 / parent-h5 287 / student 978 / teacher 221；本轮仅改 parent-h5，其他三端沿用历史计数）。
- 清理：隔离副本删除确认 **ABSENT**。

## 四、限制

- jsdom 组件测试 + Taro 构建，未做真实浏览器 E2E；未增加删除二次确认交互（如需另行产品决策）。

## 五、变更文件

| 文件 | 变更 |
|---|---|
| `frontend/parent-h5/src/pages/toc-profiles/index.tsx` | 保存完成按当前编辑态条件重置表单；保存当前档案在途时忽略删除点击 |
| `frontend/parent-h5/src/test/toc.test.tsx` | 新增 TOC-UP-042 两条回归用例 |
| `reports/toc-profile-save-edit-race-2026-12-27.md` | 本报告 |
