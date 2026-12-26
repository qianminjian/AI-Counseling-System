# 家长端 toC 设备页解绑后偏好面板残留修复（2026-12-26，DOC-157 / TOC-UP-024）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」；修复 toC 设备页解绑成功后该设备已展开的偏好面板/在途偏好状态残留（先红后绿）。
> 范围：仅 `frontend/parent-h5/src/pages/toc-devices/index.tsx` 与 `frontend/parent-h5/src/test/toc.test.tsx`；无后端/API/schema 变更；完全 mock 服务；未推送/未部署/未发布。

## 一、缺陷与证据（修复前）

- 规格/上下文：TOC-UP-010（DOC-138）为设备偏好面板增加加载/保存/竞态保护；TOC-017（DOC-148）为解绑增加在途锁和列表请求序号；`design/12` 设备绑定/远程管理：解绑后偏好应从设备/家庭清理，页面不应继续展示已解绑设备的偏好操作。
- 代码证据：`pages/toc-devices/index.tsx` 旧 `handleUnbind` 成功后仅 `void load()`，未清理该设备的偏好面板状态：
  1. 若某设备偏好面板已展开（`prefOpen === deviceCode`），解绑成功后 `prefOpen` 仍为该设备；在列表刷新完成前（或旧列表响应/后端短暂仍返回该设备时）页面继续显示该设备偏好面板，用户可对已解绑设备保存偏好；
  2. 旧的在途偏好 GET 请求序号未失效，迟到响应可继续写入 `volume/voicePersona/dialoguePref/prefLoadState/prefMsg`；`saving` 状态未复位。
- 属家长端设备管理状态一致性缺陷（后端偏好写入/设备归属仍有校验，不存在越权绕过）。

## 二、修复内容

仅修改 `frontend/parent-h5/src/pages/toc-devices/index.tsx`：

- `handleUnbind` 解绑成功后，若 `prefOpen === deviceCode`（当前展开的正是被解绑设备偏好面板）：递增 `prefRequestSeq.current`（使旧偏好 GET/保存回调失效）、清空 `prefOpen`/`prefMsg`、`prefLoadState` 复位 `loading`、`setSaving(false)`，随后执行 `void load()`。
- 保留 TOC-UP-010 偏好面板加载/保存竞态保护、TOC-UP-017 解绑在途锁/列表请求序号行为不变。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-toc-local2-IVG8AN`）

- 隔离边界同 DOC-156（mktemp 新建、77 符号链接内部、环境重定向离线、非 OS 级沙箱）。
- 红测（修复前）：`vitest run src/test/tocAuth.test.ts src/test/toc.test.tsx` 退出 1；同文件 `Tests 6 failed | 69 passed (75)`，其中新增用例「解绑成功后关闭该设备偏好面板并清理偏好状态（TOC-UP-024）」失败（旧页解绑后偏好面板仍显示「音量（0-100）：60」）。
- 绿测（修复后，与 TOC-UP-023 一并通过）：目标 2 文件 **75 passed (75)**；全量 **28 文件 / 280 测试通过** + `tsc --noEmit` 0 + `oxlint src` 0 + `taro build --type h5` 退出 0。
- 覆盖：打开设备偏好面板 → 点击解绑（mock 解绑成功且默认列表仍返回该设备以模拟刷新窗口）→ 偏好面板关闭、不再显示偏好控件。
- 隔离目录清理：复核后已删除确认 ABSENT。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `frontend/parent-h5/src/pages/toc-devices/index.tsx` | 解绑当前展开偏好面板的设备成功后清理偏好面板/状态并失效偏好请求序号 |
| `frontend/parent-h5/src/test/toc.test.tsx` | 新增解绑后关闭偏好面板回归测试 |
| `reports/toc-unbind-pref-panel-reset-2026-12-26.md` | 本报告 |
| `design/12`、`design/05`、`TASK-TRACKER.md`、`BEACON.md`、`CHANGELOG.md`、发布/商用报告 | 同步 TOC-UP-024 / DOC-157 记录与基线 |

## 五、限制

- 未验证真实设备解绑/后端偏好清理联调；后端偏好写入与设备归属校验仍为权威。外部发布门禁不变。
