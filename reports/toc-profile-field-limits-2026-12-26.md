# 家长端 toC 档案页昵称/兴趣长度前端校验补齐（2026-12-26，DOC-156 / TOC-UP-023）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」；补齐 parent-h5 档案表单前后端输入边界一致性（先红后绿）。
> 范围：仅 `frontend/parent-h5/src/utils/tocAuth.ts`、`frontend/parent-h5/src/pages/toc-profiles/index.tsx`、`frontend/parent-h5/src/test/tocAuth.test.ts`、`frontend/parent-h5/src/test/toc.test.tsx`；无后端/API/schema 变更；完全 mock 服务；未推送/未部署/未发布。

## 一、缺陷与证据（修复前）

- 后端 `TocFamilyService` 已校验昵称非空且 ≤50 字符、兴趣 ≤500 字符（超长返回 400「昵称不能超过 50 个字符」/「兴趣内容不能超过 500 个字符」）；`design/12` 档案输入边界与后端一致。
- 前端旧 `validateTocNickname` 只检查非空，无长度上限；无兴趣长度校验函数；`handleSave` 直接提交，超长输入依赖后端 400，前端无即时提示、且请求被无谓发出。属输入校验一致性/体验缺口，无安全绕过。

## 二、修复内容

- `utils/tocAuth.ts`：`validateTocNickname` 增加 trim 后长度 >50 返回「昵称不能超过 50 个字符」；新增 `validateTocInterests(interests)`：空值/空白允许（不设置），trim 后 >500 返回「兴趣内容不能超过 500 个字符」（文案对齐后端）。
- `pages/toc-profiles/index.tsx`：`handleSave` 在昵称/年龄校验后、进入保存锁前增加兴趣校验，失败直接 `setError` 返回、不发起请求。
- 保留 TOC-UP-015/016/022 既有清空 null、并发防护、年龄校验行为不变。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-toc-local2-IVG8AN`）

- 隔离边界：`mktemp -d /private/tmp/mindsafe-toc-local2-XXXXXX` 新建，复制 parent-h5 源码 + shared + `cp -cR` 克隆 `node_modules`；核验 77 个符号链接全部内部（外指 0）；`HOME`/`XDG_*`/`TMPDIR`/`npm_config_*` 重定向 + `npm_config_offline=true`；非 OS 级沙箱。
- 红测（修复前）：`vitest run src/test/tocAuth.test.ts src/test/toc.test.tsx` 退出 1；`Tests 6 failed | 69 passed (75)`（含本项 4 个 validate 用例 + 1 个 UI 用例失败；另有 TOC-UP-024 1 个 UI 用例同文件失败）。
- 绿测（修复后，含 TOC-UP-024 一并）：目标 2 文件 **75 passed (75)**；全量 **28 文件 / 280 测试通过**；`tsc --noEmit` 0；`oxlint src` 0（仅既有 warning）；`taro build --type h5` 退出 0（1 既有体积 warning）。
- 覆盖：昵称 50 字通过 / 51 字拒绝；兴趣空值/500 字通过 / 501 字拒绝；UI 昵称 51 字与兴趣 501 字均显示对应错误且不调用 `mockCreate`。
- 隔离目录清理：复核后已删除并确认 ABSENT（约 535M）。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `frontend/parent-h5/src/utils/tocAuth.ts` | 昵称长度上限 + 新增 `validateTocInterests` |
| `frontend/parent-h5/src/pages/toc-profiles/index.tsx` | 保存前兴趣长度校验 |
| `frontend/parent-h5/src/test/tocAuth.test.ts` | 新增昵称超长与兴趣校验测试 |
| `frontend/parent-h5/src/test/toc.test.tsx` | 新增昵称/兴趣超长 UI 校验测试 |
| `reports/toc-profile-field-limits-2026-12-26.md` | 本报告 |
| `design/12`、`design/05`、`TASK-TRACKER.md`、`BEACON.md`、`CHANGELOG.md`、发布/商用报告 | 同步 TOC-UP-023 / DOC-156 记录与基线 |

## 五、限制

- 前端校验不替代后端校验；未验证真实 Taro 输入组件 maxlength/实际浏览器表现；外部发布门禁不变。
