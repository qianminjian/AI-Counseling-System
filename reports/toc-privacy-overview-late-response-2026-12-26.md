# toC 隐私控制页删除后迟到清单响应防护（2026-12-26，DOC-165 / TOC-UP-030）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」。隔离副本完全 mock 验证，不访问生产/真实数据，不安装依赖，不推送/部署/发布。

## 一、问题

`frontend/parent-h5/src/pages/toc-privacy/index.tsx` 的 `load()` 无请求序号/删除态检查：若数据清单 GET 较慢，用户在清单返回前确认删除成功（页面显示「数据已删除且不可恢复」并隐藏删除入口），迟到 GET 仍会 `setOverview` 回填旧账号/档案数/设备数卡片；GET 失败也可能在成功提示旁追加旧错误。卸载后在途请求同样会 `setState`。

## 二、修复

- `toc-privacy/index.tsx`：
  - 新增 `loadSeqRef` 与 `deletedRef`；`load()` 仅当序号仍最新且未删除时更新 `overview`/`error`；
  - 删除成功后置 `deletedRef.current = true` 并递增序号，使迟到清单响应失效；
  - 卸载 cleanup 递增序号避免卸载后回写；
  - 新增测试：`toc.test.tsx` 用例「TOC-UP-030 删除成功后迟到的数据清单响应不再回填」。
- 无后端/API/schema 变更。

## 三、验证（隔离 mktemp 副本，完全 mock）

- 红测：新用例修复前失败（迟到 overview 回填后仍显示 `138****8000`/`孩子档案：2 个`）。
- 绿测：定向 `TocAssessmentPage.test.tsx` + `toc.test.tsx` **67 passed**；parent-h5 全量 **28 文件 / 282 tests passed** + `tsc --noEmit` 0 + `oxlint src` 0（仅既有 warning）+ `taro build --type h5` 退出 0（1 既有体积 warning）；覆盖率 Statements 92.07% / Branches 85.21% / Functions 86.99% / Lines 94.66% 均 ≥80%。四端前端合计 **1543 测试**。
- 隔离边界：副本 `/private/tmp/mindsafe-toc-rem-OQWD42`（`mktemp` 新建、realpath 一致、非符号链接），缓存重定向，无联网安装；副本内 3 个外部符号链接来自原树 `.ae-state/.ae-runtime/bin/python*`（未执行，删除仅移除副本内链接、目标仍存在）。清理前校验后删除并确认 **ABSENT**；原树 `dist`/`coverage` 未触碰。
- 下一步：需负责人批准后推送触发 CI；本报告不构成正式商用发布批准。
