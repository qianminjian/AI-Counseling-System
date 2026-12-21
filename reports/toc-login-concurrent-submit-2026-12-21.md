# 家长端 toC 登录页验证码/登录注册并发提交防护修复（2026-12-21，DOC-142 / TOC-UP-014）

> 任务来源：继续按负责人「继续下一项家长端核心流程非安全缺陷审查与最小修复」指令，对 parent-h5 家长端核心流程做范围有限的非安全缺陷审查，选取 toC 家庭版登录页并发重复提交与验证码倒计时定时器泄漏缺陷，先复现再最小修复并回归。
> 范围：仅 `frontend/parent-h5/src/pages/toc-login/index.tsx` 与 `frontend/parent-h5/src/test/toc.test.tsx`；无后端/API/schema 变更；全程合成手机号/验证码、完全 mock `sendTocCode`/`tocLogin`/`tocRegister`/会话保存/Taro 导航，不向真实服务发请求、不发送真实短信；未推送、未部署、未发布，未安装/下载软件或依赖、未配置凭据、未接触生产/真实数据。

## 一、缺陷与规格依据

- 规格与既有约定：
  - `design/12_家长端功能详细设计.md` §5.1 账号体系（TOC-001）：手机号验证码注册/登录（V42 toc_family_accounts，独立于校园体系），SmsService 发送验证码；
  - `design/his/85_波波小伙伴toC家庭版_方案与SPEC.md` toC-AC-1：手机号验证码注册/登录。
  - 现有 UI 明确验证码发送后进入 60 秒冷却（`cooldown > 0` 禁用按钮），登录/注册按钮已有共享 `loading` 状态，设计要求同一时间只应有一个验证码/认证请求在途，避免重复副作用与响应乱序。
- 代码证据（旧实现）：
  1. **获取验证码在途重复点击**：`handleSendCode` 没有请求在途锁；按钮仅在 `cooldown > 0` 时禁用，而 `cooldown` 只有请求成功后才会置为 60。快速点击（或网络慢时连续点击）会并发调用多次 `sendTocCode`；每次成功都 `setCooldown(60)` 并把新建的 `setInterval` 赋给 `cooldownTimerRef` 而未清理旧定时器 → 多个定时器同时递减冷却值，卸载时只清理最后一个引用，造成定时器泄漏；重复发送还可能产生多个验证码回显/短信副作用。
  2. **登录/注册并发提交**：`doAuth` 虽有 `loading` 状态与按钮 `loading` 属性，但未在函数入口用锁阻止重入，按钮也未 `disabled={loading}`。登录请求未返回时重复点登录会并发调用多次 `tocLogin`；登录在途时点击「注册新账号」还会并发调用 `tocRegister`。多个响应可能竞态执行 `saveTocSession`/`Taro.navigateTo`，导致重复请求或后返回响应覆盖会话。
- 均为家长端登录核心流程的非安全前端请求去重/状态正确性缺陷（后端仍有验证码与账号校验，不存在绕过认证）。

## 二、修复内容

仅修改 `frontend/parent-h5/src/pages/toc-login/index.tsx`：

- 获取验证码增加 `sendingCodeRef` 同步在途锁 + `sendingCode` UI 状态：`handleSendCode` 入口检查锁，校验通过后置锁与 `sendingCode=true`，`finally` 释放；按钮 `disabled={cooldown > 0 || sendingCode}` 并显示「发送中...」；在启动新倒计时前若已存在 `cooldownTimerRef` 先 `clearInterval`，避免多定时器递减/泄漏。
- 登录/注册共享 `authInFlightRef` 在途锁：`doAuth` 入口检查锁（表单校验在锁外，校验失败不占用在途状态），通过校验后置锁，`finally` 释放；登录与注册按钮增加 `disabled={loading}`。
- 保留原手机号/验证码校验、验证码回显、倒计时 60s、未卸载清理、登录/注册调用与成功跳转 `/pages/toc-profiles/index` 行为不变。

## 三、测试与证据（隔离副本）

### 3.1 隔离环境与链接/缓存核验

- 使用 `mktemp -d /tmp/mindsafe-parent-login.XXXXXX` 原子创建唯一目录 `/tmp/mindsafe-parent-login.MCFYy0`（解析路径 `/private/tmp/mindsafe-parent-login.MCFYy0`）；复制 `parent-h5` 的 `src/`、`config/` 与配置/锁文件（不含既有 `coverage/`、`dist/`）、`frontend/shared`，`node_modules` 使用 `cp -cR` 克隆；未在原工作区运行测试。
- 核验副本内 **77 个符号链接**：`outside_tmp=0`、`into_original=0`，全部解析到 `/private/tmp/mindsafe-parent-login.MCFYy0` 内。
- 工具输出配置核验：`vitest.config.ts` 使用 `__dirname` 与相对 `../shared/src`；`tsconfig.json` `noEmit: true`；Taro `outputRoot: 'dist'` 为相对路径。红测、绿测、tsc、build 均将 `HOME`、`XDG_CACHE_HOME`、`XDG_CONFIG_HOME`、`XDG_DATA_HOME`、`TMPDIR`、`npm_config_cache`、`npm_config_userconfig` 指向临时副本内新建目录；build 另设 `npm_config_offline=true`。
- **隔离限制**：已对临时副本与链接解析、可控环境变量做核验，但未做 OS 级沙箱/全文件系统审计，不能绝对证明所有外部缓存路径未被触碰；不将本地 mock 测试当作远程联调或上线验证。

### 3.2 红测记录（修复前，临时副本，完全 mock）

执行命令（真实退出码，环境重定向见 3.1）：

```text
./node_modules/.bin/vitest run src/test/toc.test.tsx > red.log 2>&1
RED_RC=1；Test Files 1 failed (1)；Tests 3 failed | 46 passed (49)
```

3 个新用例均直接因旧页目标行为失败：

- `获取验证码请求在途时重复点击只发送一次`：`toc.test.tsx:121` `expected "vi.fn()" to be called 1 times, but got 2 times` —— 旧页连续两次触发 `sendTocCode`。
- `登录请求在途时重复点击只发起一次登录请求`：`toc.test.tsx:138` `expected "vi.fn()" to be called 1 times, but got 2 times` —— 旧页连续两次触发 `tocLogin`。
- `登录请求在途时点击注册不会并发发起注册请求`：`toc.test.tsx:155` `expected "vi.fn()" to not be called at all, but actually been called 1 times` —— 旧页登录未返回时点击注册会并发触发 `tocRegister`。

### 3.3 绿测、类型检查与构建（修复后，同一隔离副本，真实退出码）

```text
# 定向
./node_modules/.bin/vitest run src/test/toc.test.tsx > targeted-green.log 2>&1
TARGETED_RC=0；Test Files 1 passed (1)；Tests 49 passed (49)

# 全量回归
./node_modules/.bin/vitest run > full-green.log 2>&1
VITEST_RC=0；Test Files 28 passed (28)；Tests 260 passed (260)

# 类型检查
./node_modules/.bin/tsc --noEmit > tsc-green.log 2>&1
TSC_RC=0

# 生产构建（npm_config_offline=true）
./node_modules/.bin/taro build --type h5 > build.log 2>&1
BUILD_RC=0（webpack 5.91.0 compiled with 1 warning：既有 entrypoint size 警告）
```

- 新增覆盖：验证码请求在途重复点击仅发送一次并正常回显；登录请求在途重复点击仅发起一次并跳转档案页；登录请求在途点击注册不触发并发注册；原有登录页 4 个校验/渲染用例、档案/设备/偏好/隐私测试全部保留通过。
- 登录页测试 `beforeEach` 对 `mockSendCode`/`mockLogin`/`mockRegister` 执行 `mockReset` 后恢复默认实现，防止 `mockImplementationOnce` 或调用历史跨用例污染。
- 从临时副本复制回原工作区的两个文件已用 `cmp` 核对与已测副本一致。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `frontend/parent-h5/src/pages/toc-login/index.tsx` | 验证码发送在途锁 + 发送中状态 + 清理既有倒计时定时器；登录/注册共享在途锁与按钮禁用 |
| `frontend/parent-h5/src/test/toc.test.tsx` | 新增 3 个红→绿并发提交回归测试；登录页 before each 重置发送/登录/注册 mock |
| `reports/toc-login-concurrent-submit-2026-12-21.md` | 本报告 |
| `design/TASK-TRACKER.md`、`design/BEACON.md`、`design/12_家长端功能详细设计.md`、`design/05_系统测试指导.md`、`reports/toc-release-readiness-2026-12-20.md`、`CHANGELOG.md` | 同步 TOC-UP-014 / DOC-142 记录与测试基线 |

## 五、任务清单阻塞（未绕过）

与上一轮相同，ToC 清单剩余项均无外部可执行条件：阿里云真实短信凭证/模板与法务口径（红线 #7）、`ENCRYPTION_ENABLED=false` 加密与迁移决策（红线 #2/#3）、硬件真机 HW-008/009/012/013（无板卡）、远程备份卷 `deploy_dbbackups`、`report/online` 首次注册信任边界设计审批、固件显式 mode 入口（缺 UI/IPC 规格与硬件）、TD-009/TD-010 远程发布验证（本轮禁止推送/部署/发布/接触生产数据）。

## 六、清理

- 临时目录 `/tmp/mindsafe-parent-login.MCFYy0` 由本轮 `mktemp -d` 新建；清理前已核验其内容仅包含本轮创建的副本、日志与重定向缓存目录（`.npmrc`、`cache`、`config`、`data`、`home`、`npm-cache`、`tmp`、`frontend`），实际路径解析为 `/private/tmp/mindsafe-parent-login.MCFYy0`，随后已删除该目录（验证 `TMP_REMOVED`，且无残留 `mindsafe-parent-login.*` 目录）。
- 未主动清理或修改项目既有 `target/`、`dist/`、`coverage/` 或其他预存构建产物；仅新增本报告并按 §四 更新文档记录。`git status` 仅显示本轮源码/文档修改，不能据此证明被忽略产物或外部缓存完全未被写入（见 §3.1 隔离限制）。
