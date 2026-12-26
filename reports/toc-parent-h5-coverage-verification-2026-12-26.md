# parent-h5 覆盖率门禁本地验证（2026-12-26，DOC-158 / TOC-COV-001）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」；验证 CI 同款 parent-h5 覆盖率门禁（四维度 ≥80%）在最新 ToC 修复后仍通过。
> 范围：只读隔离副本执行 `vitest run --coverage`，无源码/API/schema 变更；未推送/未部署/未发布，未安装依赖，未访问生产/真实数据。

## 一、验证环境

- 以 `mktemp -d /private/tmp/mindsafe-toc-cov-XXXXXX` 新建隔离目录 `/private/tmp/mindsafe-toc-cov-C5ykv5`；复制 `parent-h5` 源码（排除 `node_modules`/`dist`/`coverage`/`.swc`/`.env*`）+ `frontend/shared` + `cp -cR` 克隆 `node_modules`；核验 77 个符号链接全部指向隔离目录内（外指 0）；`HOME`/`XDG_*`/`TMPDIR`/`npm_config_cache`/`npm_config_userconfig` 重定向并 `npm_config_offline=true`；非 OS 级沙箱。
- 命令：`./node_modules/.bin/vitest run --coverage`（与 CI `frontend-build` 的 `test:coverage` 配置一致；阈值见 `frontend/parent-h5/vitest.config.ts`：lines/branches/functions/statements 均 ≥80）。

## 二、结果（真实退出码）

```text
coverage_exit=0
Coverage summary:
Statements   : 91.39% ( 807/883 )
Branches     : 84.87% ( 550/648 )
Functions    : 86.93% ( 193/222 )
Lines        : 93.98% ( 765/814 )
```

- 四维度均高于 80% 门禁（statements +11.39pp、branches +4.87pp、functions +6.93pp、lines +13.98pp）；全量 28 文件 280 测试通过（同前序 TOC-UP-023/024 验证日志）。
- ToC 相关页面覆盖（节选）：`pages/toc-profiles/index.tsx` statements 97.05 / branches 82.25 / functions 100 / lines 98.94；`pages/toc-devices/index.tsx` 91.72 / 85.71 / 81.25 / 96.87；`pages/toc-privacy/index.tsx` 96.61 / 87.5 / 91.66 / 96.49；`pages/toc-login/index.tsx` 94.2 / 79.48 / 100 / 96.82；`utils/tocAuth.ts` 100 / 94.11 / 100 / 100。
- 隔离目录清理：清理前复核为真实目录（非符号链接）、77 符号链接全部内部（外指 0）、约 532M；已删除并确认 ABSENT。

## 三、限制与结论

- 仅验证 parent-h5 前端覆盖率门禁；后端 JaCoCo 覆盖率门禁、Python 覆盖率/测试与四端 CI 全流程需在 CI/含 DB 环境执行（本机无 Docker daemon/不推送，未重跑）。
- 本次未发现覆盖率门禁回归；ToC 本地可验证项继续保持通过。外部商用发布阻塞不变（见 `reports/toc-commercial-release-push-2026-12-26.md`）。
