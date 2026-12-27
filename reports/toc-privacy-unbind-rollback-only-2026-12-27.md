# ToC 隐私删除事务与解绑 noRollbackFor 修复（2026-12-27，DOC-167 / TOC-UP-032）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」；审查 ToC 隐私删除事务与 TOC-UP-031 新增解绑事务的交互，最小修复后按隔离边界先红后绿验证。
> 范围：`DeviceService.unbind`、`TocDeviceService.unbind` 的事务注解及对应单测；无 schema/API 路径/`.env`/密钥变更；未推送、未部署、未发布。

## 一、缺陷与证据（修复前）

- 代码事实：
  1. `TocPrivacyService.deleteAllData` 标注 `@Transactional`，循环调用 `tocDeviceService.unbind(familyAccountId, deviceCode, ...)`，并以 `catch (BizException e)` 跳过单台异常/已解绑设备后继续删除档案与禁用账号（`TocPrivacyService.java`）。
  2. TOC-UP-031 已为 `TocDeviceService.unbind` 与 `DeviceService.unbind` 补齐默认 `@Transactional`（默认对 `RuntimeException` 回滚；`BizException extends RuntimeException`）。
  3. Spring 传播语义（REQUIRED）：内层事务代理捕获 `BizException` 后会按默认规则将参与的外层事务标记为 **rollback-only**；`TocPrivacyService.deleteAllData` 虽 catch 了 `BizException` 并继续，最后外层提交时会抛 `UnexpectedRollbackException`，导致整个隐私删除回滚（且调用方看到失败）。
- 既有 `TocPrivacyServiceTest.deleteAllDataSkipsFailedUnbind` 用 Mockito mock `TocDeviceService`，不经过 Spring 事务代理，因此未暴露该回归。
- 影响：隐私删除遇到任意一台已解绑/不存在的设备时，用户可能无法删除全部数据（违反 TOC-007 不可逆删除承诺），且此前新增的 `@Transactional` 保护与隐私删除的「跳过失败设备继续」语义冲突。

## 二、修复内容

- `DeviceService.unbind`：`@Transactional(noRollbackFor = BizException.class)`。
- `TocDeviceService.unbind`：`@Transactional(noRollbackFor = BizException.class)`。
- 安全性说明：两处 `unbind` 的 `BizException` 均在写操作前抛出（`requireDevice` / `requireFamilyDevice` 校验失败），不会出现「已部分写入但吞掉异常继续提交」；数据库等非业务异常仍按默认规则回滚，外层隐私删除不吞（`deleteAllDataPropagatesNonArgumentErrors` 保持）。
- 测试：
  - `DeviceServiceTest.unbindBizExceptionDoesNotMarkCallerRollbackOnly`：断言注解 `noRollbackFor` 含 `BizException`，并用 `AnnotationTransactionAttributeSource.getTransactionAttribute(...).rollbackOn(new BizException(...)) == false` 验证 Spring 事务属性语义。
  - `TocDeviceServiceTest.unbindBizExceptionDoesNotMarkCallerRollbackOnly`：同上。
  - 既有 `deviceWritesAreTransactional` / `unbindIsTransactional` 保留。

## 三、测试与证据（隔离副本 `/private/tmp/mindsafe-toc-rem-KfXJF3`）

- 隔离边界：`mktemp -d /private/tmp/mindsafe-toc-rem-XXXXXX` 原子新建，`pwd -P` 与路径一致且非符号链接；rsync 排除 `.git/node_modules/target/dist/coverage/.swc/.env*/tmp/logs/reports/.DS_Store/.ae-state/.serena/.pytest_cache/.design-qa`；`cp -cR` 克隆 `frontend/parent-h5/node_modules` 与 `~/.m2/repository` 到副本内 `home/.m2`；重定向 `HOME/XDG_CACHE_HOME/TMPDIR/npm_config_cache/MAVEN_OPTS(java.io.tmpdir,user.home)`；`mvn -o -Dmaven.repo.local=$T/home/.m2/repository` 离线执行；不联网安装依赖。
- 符号链接检查：副本内共 **77** 个符号链接，外部指向 **0**（均为 `node_modules` 内部相对链接）；未触碰原树 `target/dist/coverage`。
- 红测（修复前，定向 `DeviceServiceTest,TocDeviceServiceTest,TocAuthServiceTest,TocFamilyServiceTest`）：`Tests run: 65, Failures: 4, Errors: 0`；本项 `DeviceServiceTest.unbindBizExceptionDoesNotMarkCallerRollbackOnly` 与 `TocDeviceServiceTest.unbindBizExceptionDoesNotMarkCallerRollbackOnly` 均失败（noRollbackFor 为空 / rollbackOn 为 true）。
- 绿测（修复后）：定向 4 测试类 **65 passed**，`BUILD SUCCESS`；全量 6 模块 **2643 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**（common 46 / domain 72 / ai 530 / service 1380 / api 603 / app 12）。
- 限制：本地无真实 PostgreSQL/Spring 上下文集成测试；事务语义通过 Spring `TransactionAttribute` 单测与现有事务单测验证，真实代理行为需 CI/集成环境复核（无 Docker daemon）。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `backend/counseling-service/src/main/java/com/mindsafe/service/device/DeviceService.java` | `unbind` 增加 `noRollbackFor = BizException.class` |
| `backend/counseling-service/src/main/java/com/mindsafe/service/toc/TocDeviceService.java` | `unbind` 增加 `noRollbackFor = BizException.class` |
| `backend/counseling-service/src/test/java/com/mindsafe/service/device/DeviceServiceTest.java` | 新增事务属性不因 BizException 回滚的回归断言 |
| `backend/counseling-service/src/test/java/com/mindsafe/service/toc/TocDeviceServiceTest.java` | 同上 |
| `reports/toc-privacy-unbind-rollback-only-2026-12-27.md` | 本报告 |
