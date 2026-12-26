# Shell 单元测试固定 `/tmp` 路径写入治理（2026-12-26，DOC-145 / TEST-ISO-001）

> 任务来源：按负责人 2026-12-23 边界要求（所有记录/日志/缓存/输出只写入本轮原子新建且确认无外指链接的唯一目录，不在目录外写固定路径；核对测试绝对路径与副作用，不安全则跳过）及「整个项目商用准备」目标，对本地基线验证中发现的 shell 单测固定 `/tmp` 写入做最小治理。
> 范围：仅 `tests/unit/scripts/verify-metrics-sync-test.sh`、`tests/unit/scripts/verify-model-names-test.sh`、`tests/unit/scripts/verify-config-passthrough-test.sh`、`tests/unit/backup-common.sh`；无生产代码/后端/前端/API/schema 变更；未推送、未部署、未发布，未安装/下载依赖，未访问生产/真实数据。

## 一、问题与证据

本轮隔离基线验证检查 `tests/unit/scripts/*-test.sh` 与 `tests/unit/backup-common.sh` 的绝对路径副作用，发现 4 个脚本硬编码固定 `/tmp` 文件：

| 文件 | 旧固定路径写入 |
|------|----------------|
| `tests/unit/scripts/verify-metrics-sync-test.sh` | `> /tmp/vms-real.log`、`> /tmp/vms-fixture.log` 及后续 `grep` |
| `tests/unit/scripts/verify-model-names-test.sh` | `> /tmp/vmn-real.log` 及后续 `grep` |
| `tests/unit/scripts/verify-config-passthrough-test.sh` | `> /tmp/vcp-real.log` 及后续 `grep` |
| `tests/unit/backup-common.sh` | `> /tmp/bc_probe.out`、`cat /tmp/bc_probe.out`、结尾 `rm -f /tmp/bc_probe.out` |

风险：固定路径可能覆盖既有文件、跟随符号链接或在并发测试中互相污染；`rm -f /tmp/bc_probe.out` 可能删除非本轮创建的文件（违反「只清理可确认属本轮新建资源」边界）。在基线验证阶段未原样运行这 4 个脚本，而是在隔离目录内生成仅替换 `/tmp/` 前缀的适配副本执行（均通过），并登记为本轮待整改项。

## 二、修复内容

- `verify-metrics-sync-test.sh`：顶部新增 `TEST_ROOT=$(mktemp -d)` + `trap 'rm -rf "$TEST_ROOT"' EXIT`；两份日志写入 `"$TEST_ROOT/vms-real.log"` / `"$TEST_ROOT/vms-fixture.log"`；fixture 目录改为 `$TEST_ROOT/fixture` 复用同一清理 trap。
- `verify-model-names-test.sh`：复用既有 `TEST_ROOT=$(mktemp -d)`，日志改为 `"$TEST_ROOT/vmn-real.log"`。
- `verify-config-passthrough-test.sh`：复用既有 `TEST_ROOT=$(mktemp -d)`，日志改为 `"$TEST_ROOT/vcp-real.log"`。
- `backup-common.sh`：新增 `PROBE_OUT=$(mktemp)` + `trap 'rm -f "$PROBE_OUT"' EXIT`，探针输出写入 `"$PROBE_OUT"`，删除结尾固定 `rm -f /tmp/bc_probe.out`（由 trap 清理本轮自建临时文件）。
- 四个脚本均在 `TMPDIR` 重定向时通过 `mktemp` 落到调用方指定临时目录；未改变任何断言语义。

## 三、验证证据（隔离副本 `/private/tmp/mindsafe-commercial-dCAVLI`）

- 修复前只读核查固定路径元数据：`/tmp/vms-real.log`、`/tmp/vms-fixture.log`、`/tmp/vmn-real.log`、`/tmp/vcp-real.log`、`/tmp/bc_probe.out` 均为 `ABSENT`（未创建/未触碰）。
- 修复后将 4 个文件同步到隔离目录，在 `HOME`/`TMPDIR`/`XDG_*` 指向隔离目录内子目录的条件下**原样**（未做路径替换）运行：

```text
verify-metrics-sync-test.sh       exit=0  PASS=7 FAIL=0
verify-model-names-test.sh        exit=0  DA-09 测试结果：10 通过 / 0 失败
verify-config-passthrough-test.sh exit=0  D-10 测试结果：12 通过 / 0 失败
backup-common.sh                  exit=0  全部通过 ✓
```

- 运行后再次只读检查上述 5 个固定路径：全部仍为 `ABSENT`；日志/探针仅落在 `mktemp` 创建的隔离目录内并由 trap 清理。
- 其余 13 个 shell 单测在隔离副本前置基线中已全部通过（check-commit 10/10、db-rollback-drill 14/14、deploy-audit 33/33、deploy-lib 32/32、deploy-metrics 38/38、gen-changelog 15/15、gen-device-code 8/8、gen-openapi-snapshot PASS=11 FAIL=0、prepare-funasr 10/10、verify-doc-numbers 6/6、verify-nginx-host / verify-remote-dir / verify-ser-enabled 全部通过）；本轮 4 个脚本修改后均已单独复跑通过。

## 四、变更文件

| 文件 | 变更 |
|------|------|
| `tests/unit/scripts/verify-metrics-sync-test.sh` | `mktemp -d` + trap；日志与 fixture 移入 `$TEST_ROOT` |
| `tests/unit/scripts/verify-model-names-test.sh` | 日志移入既有 `$TEST_ROOT` |
| `tests/unit/scripts/verify-config-passthrough-test.sh` | 日志移入既有 `$TEST_ROOT` |
| `tests/unit/backup-common.sh` | `mktemp` 探针文件 + trap 清理，移除固定 `/tmp/bc_probe.out` |
| `reports/test-shell-isolation-hardening-2026-12-26.md` | 本报告 |
| `design/TASK-TRACKER.md`、`design/BEACON.md`、`design/05_系统测试指导.md`、`CHANGELOG.md` | 同步 TEST-ISO-001 / DOC-145 记录 |

## 五、限制

- 仅在本地隔离副本（macOS + 系统 bash 3.2）验证；未在 Linux CI 实际调度环境执行（CI `shell-tools-test` 将原样执行这四个脚本，属后续 CI 验证范围）。
- 本治理只消除固定 `/tmp` 路径，不改变测试覆盖范围；商用准备其余外部阻塞项不变。
