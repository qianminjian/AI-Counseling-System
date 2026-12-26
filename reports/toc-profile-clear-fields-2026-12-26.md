# 家长端 toC 孩子档案清空可选字段不持久化修复（2026-12-26，DOC-143 / TOC-UP-015）

> 任务来源：按负责人 2026-12-23/26 指令，以「整个项目商用准备」为目标核对真实现状并持续推进可本地安全完成的工作。本轮先补做隔离基线验证，再修复 toC 孩子档案编辑清空可选字段不生效缺陷（先红后绿）。
> 范围：仅 `backend/counseling-domain/.../TocChildProfileMapper.java`、`backend/counseling-service/.../TocFamilyService.java`、`backend/counseling-service/src/test/.../TocFamilyServiceTest.java`、`frontend/parent-h5/src/pages/toc-profiles/index.tsx`、`frontend/parent-h5/src/services/toc.ts`、`frontend/parent-h5/src/test/toc.test.tsx`；无数据库 schema/迁移/API 路径/OpenAPI 形状变更；未推送、未部署、未发布，未访问生产/真实数据，未安装/下载软件或依赖，未配置凭据。

## 一、缺陷与规格依据

- 规格与既有约定：
  - `design/12_家长端功能详细设计.md` 家庭档案（TOC-002）：多孩档案 CRUD + `family_account_id` 数据隔离；性别支持未指定/清空（影子用户同步见 `UserMapper.updateTocShadowProfile`）。
  - `TocChildProfileCreateDTO` 注释明确：更新档案仍用 Map 以 `containsKey` 区分「未传」与「传 null」；V42 `toc_child_profiles` 的 `age`/`gender`/`interests` 列均可空（`INT`/`VARCHAR` 无 NOT NULL）。
  - `TocFamilyService.updateProfile` 旧实现已按 `containsKey` 处理清空（`parseAge(null)`、`normalizeGender("")`、`validateInterests("")` 均返回 null），说明清空是既定语义。
- 代码证据（旧实现）：
  1. **前端丢弃清空信号**：`pages/toc-profiles/index.tsx` 的 `handleSave` 构造 `age: age ? Number(age) : undefined`、`gender: gender || undefined`、`interests: interests.trim() || undefined`；编辑时清空输入框后这些字段值为 `undefined`，请求序列化（JSON）会丢弃键，后端无法区分「未传」与「清空」。
  2. **后端持久化跳过 null**：`TocFamilyService.updateProfile` 调用 `profileMapper.updateById(profile)`；MyBatis-Plus 全局未配置 `update-strategy`（默认 `NOT_NULL`），`TocChildProfile` 字段无 `updateStrategy=ALWAYS` 注解，因此即使服务层得到 null，生成的 UPDATE 也会跳过 null 列，旧年龄/兴趣/性别残留（刷新后重新出现）。同类问题项目此前在 `UserMapper.updateTocShadowProfile` 已用显式 SET 解决，但档案表漏改。
  3. 既有单测 `TocFamilyServiceTest` 仅 mock mapper 校验参数/异常，未覆盖清空与持久化调用；前端测试只覆盖「改名」未覆盖清空。

## 二、修复内容

- 后端：
  - `TocChildProfileMapper` 新增 `updateProfileFields(...)`：`@Update` 显式 SET `nickname/age/gender/interests/updated_at`，WHERE 同时带 `profile_id` 与 `family_account_id`（归属条件二次防线），允许可选字段写入 null。
  - `TocFamilyService.updateProfile` 不再调用 `updateById`，改为调用 `updateProfileFields(profileId, familyAccountId, nickname, age, gender, interests, updatedAt)`；未提交字段沿用从库中加载的原值，完整保留部分更新语义。
- 前端：
  - `services/toc.ts` 新增 `TocProfileUpsertBody`（可选字段允许 `null`，表示显式清空），`createTocProfile`/`updateTocProfile` 使用该类型。
  - `pages/toc-profiles/index.tsx` 的 `handleSave` 对清空的可选字段显式提交 `null`：`age: trimmedAge ? Number(trimmedAge) : null`、`gender: gender || null`、`interests: interests.trim() || null`。昵称非空校验、编辑回填、添加/编辑/删除/导航等既有行为保持不变。

## 三、测试与证据（隔离副本）

### 3.1 隔离环境与链接/缓存核验

- 本轮以 `mktemp -d /private/tmp/mindsafe-commercial-XXXXXX` 原子新建唯一隔离目录 `/private/tmp/mindsafe-commercial-dCAVLI`；前端四端源码（排除 `node_modules`/`dist`/`coverage`/`.swc`/`.env*`）+ `cp -cR` 克隆的 `node_modules`；后端源码（排除 `target`/`__pycache__`/`.pytest_cache`/`.env*`）；`~/.m2` 克隆至隔离目录 `home/.m2`；shell 测试需要的 `tests/`、`scripts/`、`deploy/`、`deploy.sh`、`service-manager.sh`、`DEPLOY-GUIDE.md` 与 `firmware/` 同步至隔离目录。
- 核验副本内 **116 个符号链接**：全部解析在 `/private/tmp/mindsafe-commercial-dCAVLI` 内，外指链接 0。
- 运行测试/构建时将 `HOME`、`XDG_CACHE_HOME`、`XDG_CONFIG_HOME`、`XDG_DATA_HOME`、`TMPDIR`、`npm_config_cache`、`npm_config_userconfig` 重定向至隔离目录内新建子目录；前端与后端分别强制离线（`npm_config_offline=true`、`mvn -o -Dmaven.repo.local=<隔离>/home/.m2/repository`）；前端测试/构建/tsc/lint 均在隔离副本执行，未在原工作区写入构建产物。
- **未原样执行的 shell 测试**：`verify-metrics-sync-test.sh`、`verify-model-names-test.sh`、`verify-config-passthrough-test.sh` 与 `tests/unit/backup-common.sh` 硬编码 `/tmp/*.log` 或 `/tmp/bc_probe.out`（后者还 `rm -f`），为避免覆盖/删除固定路径既有文件未原样运行；改在隔离目录生成仅替换这些 `/tmp/` 前缀为隔离目录的适配副本执行，结果全部通过（见 §3.4），并已在商用准备记录中登记为待整改的测试隔离卫生问题。
- **隔离限制**：已做副本符号链接/环境变量重定向核验，但非 OS 级沙箱，不能绝对证明所有外部缓存路径未被触碰；不将本地 mock/单测当作生产依赖联调或上线验证。

### 3.2 全项目基线验证（修复前，隔离副本，真实退出码）

| 范围 | 结果 |
|------|------|
| 后端 `mvn -o test`（JDK 21.0.11 + Maven 3.9.15） | BUILD SUCCESS；6 模块合计 **2631** 测试 0 失败（`counseling-common` 46 / `counseling-domain` 72 / `counseling-ai` 530 / `counseling-service` 1368 / `counseling-api` 603 / `counseling-app` 12，2 skipped）；耗时 16s |
| admin-web vitest | 23 文件 **64** 测试通过 |
| parent-h5 vitest（修复前） | 28 文件 **260** 测试通过 |
| student-h5 vitest | 78 文件 **976** 测试通过 |
| teacher-web vitest | 35 文件 **221** 测试通过 |
| 四端 tsc / build | admin-web、student-h5、teacher-web：`tsc`+`vite build` 退出 0；parent-h5：`tsc --noEmit`+`taro build --type h5` 退出 0 |
| oxlint | `oxlint src` 四端退出 0（仅既有 warning）；直接全目录 `oxlint` 在隔离副本对 admin-web/parent-h5 退出 1，原因是副本缺少 `.git` 上下文且二者无 `.gitignore`（student/teacher 有 `.gitignore` 忽略 `node_modules`），扫描了 `node_modules` 第三方文件（项目源码 0 error），属隔离副本环境差异，非项目源码 lint 失败 |
| shell 单测（13 个安全脚本，隔离副本） | 全部退出 0：check-commit 10/10、db-rollback-drill 14/14、deploy-audit 33/33、deploy-lib 32/32、deploy-metrics 38/38、gen-changelog 15/15、gen-device-code 8/8、gen-openapi-snapshot PASS=11 FAIL=0、prepare-funasr 10/10、verify-doc-numbers 6/6、verify-nginx-host / verify-remote-dir / verify-ser-enabled 全部通过 |
| shell 单测（4 个固定 `/tmp` 脚本适配副本） | verify-config-passthrough 12/12、verify-metrics-sync 7/7、verify-model-names 10/10、backup-common 全部通过 |
| voice-service pytest（`tmp/venv-voice`，`PYTHONDONTWRITEBYTECODE=1 -p no:cacheprovider`） | **56 passed, 1 skipped** |
| tts-service pytest（同上解释器） | **99 passed, 9 failed**：隔离环境缺少 `dashscope`/`edge-tts`（`requirements-lite.txt` 未在本地预装），失败均为 `NameError: ResultCallback`（SDK 缺失路径），记为环境缺依赖，未联网安装；CI 的 `python-services-test` 安装 `requirements-lite.txt` 后应覆盖，但本地未通过 |
| firmware host tests | **63 host checks passed**（cc + ASan/UBSan，隔离副本 + 隔离 TMPDIR） |
| `tests/e2e/toc-device-sim.py` 语法检查 | `py_compile` 退出 0（`PYTHONDONTWRITEBYTECODE=1`，未产生新 `.pyc`） |
| Docker Build Smoke | **未执行**：本机 Docker daemon 不可用（`docker info` 失败），记为环境限制，未安装/替换 Docker |

### 3.3 TOC-UP-015 红测（修复前，隔离副本）

```text
# 后端：先仅补 Mapper 显式更新方法签名，服务仍走旧 updateById
mvn -o -B ... -f <隔离>/backend/pom.xml test > backend-red.log 2>&1
MVN_RC=1；counseling-service 模块 Tests run: 1370, Failures: 2, Errors: 0, Skipped: 2
- TocFamilyServiceTest.updateClearsOptionalFields：期望 updateProfileFields(...) 收到 null 字段，旧实现调用 updateById → 未调用失败
- TocFamilyServiceTest.updatePartialKeepsOtherFields：旧实现未走显式更新方法 → 未调用失败

# 前端
./node_modules/.bin/vitest run src/test/toc.test.tsx > frontend-red.log 2>&1
VITEST_RC=1；Test Files 1 failed (1)；Tests 1 failed | 49 passed (50)
- 编辑档案：清空年龄/兴趣/性别时显式提交 null（TOC-UP-015）：旧页提交 undefined，waitFor 断言失败
```

### 3.4 TOC-UP-015 绿测与回归（修复后，同一隔离副本）

```text
# 后端全量
mvn -o -B ... -f <隔离>/backend/pom.xml test > backend-green.log 2>&1
MVN_RC=0；BUILD SUCCESS
模块合计：46 + 72 + 530 + 1370 + 603 + 12 = 2633 tests，0 failures，0 errors，2 skipped
TocFamilyServiceTest：10 tests passed（新增 2 个）

# 前端定向
./node_modules/.bin/vitest run src/test/toc.test.tsx > frontend-green.log 2>&1
VITEST_RC=0；1 文件 50 passed

# 前端全量
./node_modules/.bin/vitest run > parent-full-green.log 2>&1
VITEST_RC=0；Test Files 28 passed (28)；Tests 261 passed (261)

# 类型检查 / lint / 构建
./node_modules/.bin/tsc --noEmit              → TSC_RC=0
./node_modules/.bin/oxlint src                → LINT_RC=0（仅既有 warning）
./node_modules/.bin/taro build --type h5      → BUILD_RC=0（webpack 5.91.0 compiled with 1 warning：既有体积提示）
```

- 覆盖用例：清空年龄/兴趣/空白性别 → 后端返回 null 并向 Mapper 显式传 null（不再调用 `updateById`）；仅提交年龄时保留昵称/性别/兴趣；前端清空年龄/兴趣/空白性别提交显式 `null`；既有 260 个 parent-h5 用例与后端 2631 个用例全部保持通过。
- 从隔离副本复制回原工作区的修改文件已核对与已测副本一致（修复提交前通过 diff 复核）。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `backend/counseling-domain/src/main/java/com/mindsafe/domain/mapper/TocChildProfileMapper.java` | 新增 `updateProfileFields` 显式 SET 更新（允许可选字段为 null，WHERE 带档案归属条件） |
| `backend/counseling-service/src/main/java/com/mindsafe/service/toc/TocFamilyService.java` | 更新档案改调 `updateProfileFields`，不再走跳过 null 的 `updateById` |
| `backend/counseling-service/src/test/java/com/mindsafe/service/toc/TocFamilyServiceTest.java` | 新增清空持久化与部分更新保留字段 2 个回归测试 |
| `frontend/parent-h5/src/pages/toc-profiles/index.tsx` | 清空可选字段显式提交 `null` |
| `frontend/parent-h5/src/services/toc.ts` | 新增 `TocProfileUpsertBody`（允许显式 null） |
| `frontend/parent-h5/src/test/toc.test.tsx` | 新增清空可选字段提交 null 回归测试 |
| `reports/toc-profile-clear-fields-2026-12-26.md` | 本报告 |
| `design/TASK-TRACKER.md`、`design/BEACON.md`、`design/12_家长端功能详细设计.md`、`design/05_系统测试指导.md`、`reports/toc-release-readiness-2026-12-20.md`、`CHANGELOG.md` | 同步 TOC-UP-015 / DOC-143 记录与测试基线 |

## 五、未覆盖 / 限制

- 本地未执行 `TocFamilyService` 经由真实 PostgreSQL 的端到端更新回读（本机无 Docker daemon/可用隔离数据库），后端以 Mockito 调用断言 + Mapper 显式子段 SQL 静态核对验证；真实数据库行级持久化仍需 CI `backend-build-test`（含 PostgreSQL 服务）或后续隔离环境确认。
- 前端清空性别依赖后端支持空白字符串归 null；UI「暂不设置」仍提交 `UNSPECIFIED`（既有语义）；如需把「暂不设置」改为物理清空 null 属交互/接口语义变更，需负责人确认，未擅自改。
- 商用准备其他阻塞项不变（合规备案/法务口径/短信与企微凭据/加密启用决策/硬件真机/生产重建审批/备份卷与恢复演练等，详见商用准备报告）。
