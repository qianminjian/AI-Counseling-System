# toC 成长观察缺少 profileId 分支旧请求失效修复（2026-12-26，DOC-164 / TOC-UP-029）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」。隔离副本完全 mock 验证，不访问生产/真实数据，不安装依赖，不推送/部署/发布。

## 一、问题

`frontend/parent-h5/src/pages/toc-assessment/index.tsx` 的 `load()` 在 `profileId` 缺失时直接清空状态并返回，**未递增** `loadSeqRef`。若此前已有带 profileId 的请求在途，随后路由变为缺少 profileId，它仍被视为「最新请求」：迟到响应会回填旧孩子数据与周报，覆盖「缺少孩子档案信息」错误态并显示过期内容（TOC-UP-019 修复了切换孩子与卸载分支，遗漏此分支）。

## 二、修复

- `toc-assessment/index.tsx`：`!profileId` 分支先 `loadSeqRef.current += 1` 使在途请求失效，并复位 `weeklyUnavailable`、`data`、`weeklyReport`、`error`、`loading`。
- 新增测试：`TocAssessmentPage.test.tsx` 用例「TOC-UP-029 切换到缺少 profileId 时旧请求迟到不覆盖错误态」。
- 无后端/API/schema 变更。

## 三、验证（隔离 mktemp 副本，完全 mock）

- 红测：新用例修复前失败（旧请求解析后仍渲染「小明」）。
- 绿测：定向 `TocAssessmentPage.test.tsx` + `toc.test.tsx` **67 passed**；parent-h5 全量 **28 文件 / 282 tests passed** + `tsc --noEmit` 0 + `oxlint src` 0（仅既有 warning）+ `taro build --type h5` 退出 0（1 既有体积 warning）；覆盖率 Statements 92.07% / Branches 85.21% / Functions 86.99% / Lines 94.66% 均 ≥80%。四端前端合计 **1543 测试**（admin 64 / parent 282 / student 976 / teacher 221）。
- 隔离边界：副本 `/private/tmp/mindsafe-toc-rem-OQWD42`（`mktemp` 新建、realpath 一致、非符号链接），重定向 HOME/XDG/TMPDIR/npm 缓存，`cp -cR` 本机缓存依赖，无联网安装；副本内 3 个外部符号链接来自原树 `.ae-state/.ae-runtime/bin/python*`（未执行，删除仅移除副本内链接、目标仍存在）。清理前校验后删除并确认 **ABSENT**；原树 `dist`/`coverage` 未触碰。
- 下一步：需负责人批准后推送触发 CI；本报告不构成正式商用发布批准。
