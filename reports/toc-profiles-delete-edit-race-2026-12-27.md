# parent-h5 toC 档案页删除在途切换编辑态误清空修复（2026-12-27，DOC-170 / TOC-035）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」；审查 parent-h5 toC 档案页异步回调闭包状态，最小修复后按隔离边界先红后绿验证。
> 范围：`frontend/parent-h5/src/pages/toc-profiles/index.tsx` 与 `src/test/toc.test.tsx`；无后端/API/schema 变更；未推送、未部署、未发布。

## 一、缺陷与证据（修复前）

- 代码事实：`handleDelete(profileId)` 在 `await deleteTocProfile(profileId)` 之后使用闭包捕获的 `editingId` 判断「删除的是否当前正在编辑的档案」：
  ```
  if (editingId === profileId) { setEditingId(''); ...清空表单... }
  ```
- 并发/异步场景：用户编辑档案 A 并点击删除 A（请求在途），在响应返回前点击编辑档案 B；`handleDelete` 闭包中 `editingId` 仍为 A，删除 A 成功后会把当前已经切换到 B 的编辑态与表单清空，用户输入丢失/误退出编辑。
- 既有 TOC-UP-016 测试只覆盖删除正在编辑同一档案后退出编辑态，没有覆盖删除在途切换到编辑其他档案。

## 二、修复内容

- `toc-profiles` 新增 `editingIdRef` 同步记录最新编辑档案 ID：
  - `handleEdit` 设置 `editingIdRef.current = p.profileId`；
  - 保存成功重置表单时清空 ref；
  - `handleDelete` 删除成功后仅当 `editingIdRef.current === profileId` 时清空编辑态与表单。
- 其他保存/删除在途锁、列表请求序号与校验逻辑不变。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-toc-rem-KfXJF3`）

- 隔离边界同 DOC-167（mktemp 新建、realpath 一致非符号链接、77 个符号链接全部内部 0 外指、缓存/临时目录重定向、完全 mock 服务与 Taro、无真实网络请求、不触碰原树产物）。
- 红测（修复前，`toc.test.tsx` + `DeviceConfigPage.test.tsx`）：`Test Files 2 failed (2)；Tests 3 failed | 71 passed (74)`；本项「TOC-UP-035 删除在途时切换到编辑其他档案，删除完成不误清空新编辑态」失败（删除完成后 `保存修改` 消失/表单被清空）。
- 绿测（修复后）：定向 **2 files / 74 passed**；parent-h5 全量 **28 files / 285 passed** + `tsc --noEmit` 0 + `oxlint src` 0（仅既有 2 条 warning：`report/index.tsx:38`、`device/index.tsx:105`）+ `taro build --type h5` 退出 0（1 条既有 entrypoint 体积 warning）+ `vitest run --coverage` 四维度 **Statements 92.43% / Branches 85.56% / Functions 87.55% / Lines 94.88%**（均 ≥80%）。
- 四端前端合计 **1546 tests**（admin 64 / parent-h5 285 / student 976 / teacher 221；本轮仅改动 parent-h5，其余三端沿用历史计数未重跑）。
- 限制：jsdom 组件测试 + Taro 构建，未做真实浏览器 E2E。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `frontend/parent-h5/src/pages/toc-profiles/index.tsx` | 新增 `editingIdRef`，删除完成回调按最新编辑态决定是否清空表单 |
| `frontend/parent-h5/src/test/toc.test.tsx` | 新增 TOC-UP-035 删除在途切换编辑另一档案回归用例 |
| `reports/toc-profiles-delete-edit-race-2026-12-27.md` | 本报告 |
