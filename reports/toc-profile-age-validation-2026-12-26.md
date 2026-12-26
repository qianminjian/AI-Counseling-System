# 家长端 toC 档案页年龄前端校验修复（2026-12-26，DOC-155 / TOC-UP-022）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」；继续审查 parent-h5 toC 档案页输入校验，发现年龄非数字/越界会被静默置 null 或提交无效值，补前端校验（先红后绿）。
> 范围：仅 `frontend/parent-h5/src/utils/tocAuth.ts`、`frontend/parent-h5/src/pages/toc-profiles/index.tsx`、`frontend/parent-h5/src/test/tocAuth.test.ts`、`frontend/parent-h5/src/test/toc.test.tsx`；无后端/API/schema 变更；完全 mock 服务，不向真实服务发请求；未推送/未部署/未发布。

## 一、缺陷与证据（修复前）

- 规格：`TocChildProfileCreateDTO`/`TocFamilyService` 后端已校验昵称≤50、年龄 1-18、性别枚举、兴趣≤500；`design/12` 档案页年龄允许为空（不设置），填写时应在 1-18 范围内且为整数。
- 代码证据：`pages/toc-profiles/index.tsx` 旧 `handleSave` 仅校验昵称，`body.age = trimmedAge ? Number(trimmedAge) : null`：
  1. 输入非数字（如 `abc`）时 `Number('abc') = NaN`，序列化 JSON 时 `NaN` 变 `null`，后端收到 null 会**静默清空/不设置年龄**而非报错；
  2. 输入小数/负数/越界（如 `1.5`、`19`）仍发起请求依赖后端 400，前端无即时提示；
  3. 旧 `validateTocNickname` 附近无年龄校验纯函数，`tocAuth.test.ts` 无年龄覆盖。

## 二、修复内容

- `utils/tocAuth.ts` 新增 `validateTocAge(age: string): string | null`：空值/空白允许（返回 null，表示不设置）；非纯数字（含小数/负数/字母）返回「年龄格式不正确」；整数超出 1-18 返回「年龄需在 1-18 之间」（对齐后端文案与语义）。
- `pages/toc-profiles/index.tsx` 的 `handleSave` 在昵称校验后、进入在途锁前增加 `validateTocAge(age)` 校验，错误直接 `setError` 并返回，不发起请求（不占用保存状态）；`body.age` 仍按 `trimmedAge ? Number(trimmedAge) : null` 传数字或显式 null 清空。
- 保留 TOC-UP-015 清空字段显式 null 与 TOC-UP-016 保存/删除并发防护等行为不变。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-toc-local-c7wQZO`）

- 隔离边界同 DOC-154（mktemp 新建、77 符号链接外指 0、环境重定向离线、非 OS 级沙箱）。
- 红测（修复前）：`vitest run src/test/tocAuth.test.ts src/test/toc.test.tsx` 退出 1；`Tests 5 failed | 64 passed (69)` —— 4 个 `validateTocAge` 用例（函数未实现）+ 1 个 UI 用例「创建档案：年龄越界/非整数时前端校验报错且不调接口（TOC-UP-022）」失败。
- 绿测（修复后，同一隔离副本）：目标 2 文件 **69 passed (69)**；全量 `vitest run` **28 文件 / 274 测试通过**；`tsc --noEmit` 0；`oxlint src` 0（仅既有 warning）；`taro build --type h5` 退出 0（webpack 5.91.0 compiled with 1 既有体积 warning）。
- 覆盖：`validateTocAge` 空值通过、1/8/18 通过、`abc`/`1.5`/`-1` 格式错误、`0`/`19` 范围错误；UI 输入 `19` 显示「年龄需在 1-18 之间」且不调用 `mockCreate`，输入 `1.5` 显示「年龄格式不正确」且不调用 `mockCreate`。
- 隔离目录清理：复核后已删除并确认 ABSENT（详见 DOC-154）。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `frontend/parent-h5/src/utils/tocAuth.ts` | 新增 `validateTocAge` |
| `frontend/parent-h5/src/pages/toc-profiles/index.tsx` | 保存前校验年龄，错误不提交 |
| `frontend/parent-h5/src/test/tocAuth.test.ts` | 新增 `validateTocAge` 4 组纯函数测试 |
| `frontend/parent-h5/src/test/toc.test.tsx` | 新增年龄越界/非整数 UI 校验测试 |
| `reports/toc-profile-age-validation-2026-12-26.md` | 本报告 |
| `design/12`、`design/05`、`TASK-TRACKER.md`、`BEACON.md`、`CHANGELOG.md`、发布/商用报告 | 同步 TOC-UP-022 / DOC-155 记录与基线 |

## 五、限制

- 前端校验不能替代后端校验（后端 `TocFamilyService` 校验仍保留）；未验证真实 Taro 数字键盘输入限制/浏览器实际行为，仅 jsdom 组件测试 + Taro 构建通过。
- 外部发布门禁不变。
