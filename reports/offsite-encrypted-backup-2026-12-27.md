# 异机加密备份与定期恢复演练实施记录（2026-12-27，DOC-178 / OPS-BACKUP-001）

> 任务来源：负责人 2026-12-27 对「将 `ENCRYPTION_KEY` 与周期 DB dump 离线/异机加密保存并定期恢复演练」建议回复「按建议执行」。
> 范围：本机（macOS）作为生产服务器异机备份端；新增备份/恢复演练脚本与 launchd 定时任务、Keychain 备份口令、首次加密备份与恢复演练。**不改生产数据库/业务代码，不打印任何密钥/口令明文。**

## 一、已落地的备份链路

```
生产服务器每日 02:00 cron (/guju/mindsafe/deploy/backup.sh)
  → pg_dump 到 mindsafe_dbbackups 卷 + pg_restore --list 完整性校验（daily/weekly/monthly 保留）
本机每日 03:20 launchd (com.mindsafe.offsite-backup)
  → SSH 拉取服务器最新 daily dump（二次 pg_restore --list 校验）
  → GPG AES-256 对称加密（口令存 macOS Keychain）流式写入本机异机目录（明文不落盘）
  → 解密回读与服务器原文 SHA-256 比对一致
  → 单独拉取 ENCRYPTION_* 四个环境变量并加密保存（仅 ENCRYPTION_ENABLED/KEY/KEY_VERSION/PREVIOUS_KEYS）
  → 写入不含密钥的 manifest（dump 名/SHA-256/表计数快照）；保留最近 14 份日备份与 14 份密钥备份
本机每月 1 日 04:30 launchd (com.mindsafe.offsite-restore-drill)
  → 解密最新 dump + 密钥备份（校验密钥格式/版本/旧密钥）
  → 经 SSH 管道送入远端离线隔离容器（--network none pgvector/pgvector:pg16）
  → pg_restore --no-owner --no-privileges --exit-on-error 恢复 → 校验 Flyway 版本与表计数 → 清理容器
```

## 二、位置、脚本与定时任务

| 项目 | 路径/标识 |
|---|---|
| 异机备份目录（700） | `/Users/minjianq/Library/Application Support/MindSafe/offsite-backups/`（daily/keys/manifests/logs/drills） |
| 备份脚本（仓库源） | `scripts/offsite-backup.sh` |
| 恢复演练脚本（仓库源） | `scripts/offsite-restore-drill.sh` |
| launchd 模板（仓库） | `deploy/launchd/com.mindsafe.offsite-backup.plist`、`deploy/launchd/com.mindsafe.offsite-restore-drill.plist` |
| 已安装脚本拷贝（700） | `/Users/minjianq/Library/Application Support/MindSafe/bin/{offsite-backup.sh,offsite-restore-drill.sh}` |
| 已安装 LaunchAgent | `~/Library/LaunchAgents/com.mindsafe.offsite-backup.plist`（每日 03:20）、`com.mindsafe.offsite-restore-drill.plist`（每月 1 日 04:30） |
| 备份口令 | macOS 登录 Keychain：service `mindsafe-offsite-backup`，account `mindsafe`（随机生成 32 字节，未打印/未写入仓库；脚本通过 Keychain 读取后仅在管道内使用） |
| 日志 | `offsite-backups/logs/offsite-backup.log`、`logs/restore-drill.log`、`logs/launchd-*.{out,err}.log` |

- **路径调整说明**：首次安装后发现 macOS TCC 阻止 launchd 读取 `~/Documents` 下脚本（`Operation not permitted`），已将本轮新建的备份目录迁移到 `~/Library/Application Support/MindSafe/` 并把脚本装入同目录 `bin/`（仓库源仍在项目 `scripts/`）；旧 `/Users/minjianq/Documents/66-Project/T3/mindsafe-offsite-backups` 已不存在。迁移后重载 LaunchAgent 并实测 `launchctl kickstart`：两个任务均成功（last exit code 0，Keychain 在 launchd 上下文可访问）。
- 仓库脚本后续如修改，需要同步复制到 `Application Support/MindSafe/bin/` 覆盖安装拷贝（报告与 README 记录该注意点）。

## 三、首次执行证据（2026-12-27）

- 服务器先取清库后的新备份：`mindsafe_20261227_101750.dump`（144K，`backup.sh` 完整性校验通过；daily/weekly 已保留）。
- 异机加密 DB 备份：`offsite-backups/daily/mindsafe_20261227_101750.dump.gpg`（31,746 bytes，600；GPG AES256 对称加密）；解密回读 SHA-256 `4c47da98f38c7a328875686dd9040d72a6abffca894eff707ce9028548a3af10` 与服务器原文一致。
- 加密密钥配置备份：`offsite-backups/keys/encryption-env-20261227_102041.env.gpg`（仅 4 个 `ENCRYPTION_*` 键；解密校验 `ENCRYPTION_ENABLED=true`、`ENCRYPTION_KEY` base64 32 字节有效、版本 1、旧密钥格式校验；不打印内容）。
- 清单：`offsite-backups/manifests/mindsafe_20261227_101750.dump.manifest.txt`（dump 名/SHA-256/key 备份文件名/UTC 时间/计数快照：tenants=3、users=4、toc_family_accounts=0、toc_child_profiles=0、device=0）。
- **恢复演练结果**：`drills/restore-drill-20261227_102051.log` **result=PASS**；离线隔离 pgvector/pgvector:pg16 容器恢复成功；Flyway 最新版本 **50**；恢复计数与 manifest 一致（tenants 3 / users 4 / toc_family_accounts 0 / toc_child_profiles 0 / device 0；加密手机号行 0，因当前为清库后空业务表；密钥备份格式校验通过）。演练容器已自动清理（未残留）。
- launchd 定时任务实测：`com.mindsafe.offsite-backup` kickstart 运行成功（exit 0，生成 `keys/encryption-env-20261227_102007.env.gpg` 等）；`com.mindsafe.offsite-restore-drill` kickstart 运行成功（exit 0，`drills/restore-drill-20261227_102021.log` PASS）。两任务 `launchctl print` 均为已加载的 LaunchAgent（gui/501）。
- 早期调试记录：首次恢复演练曾出现 psql 分隔符与 Flyway `max(version)` 字典序问题（日志中有一次 ERROR 记录），修正为 `-A -t -F '|'` 与按 `installed_rank` 取最新版本后通过；脚本另行补充了密钥轮换后 `ENCRYPTION_PREVIOUS_KEYS` 非空时的格式校验。

## 四、使用与灾备恢复说明（重要）

1. **取出备份口令（仅你本机账号可读，不要粘贴到聊天/工单）**：
   ```bash
   security find-generic-password -a mindsafe -s mindsafe-offsite-backup -w
   ```
2. **解密查看/恢复密钥配置**（命令在原机执行；输出勿落盘到未加密位置）：
   ```bash
   gpg --batch --pinentry-mode loopback --passphrase-fd 3 --decrypt \
     "$HOME/Library/Application Support/MindSafe/offsite-backups/keys/<文件>.env.gpg" \
     3< <(security find-generic-password -a mindsafe -s mindsafe-offsite-backup -w)
   ```
3. **解密 DB dump**（GPG 解密得到 pg_dump custom 格式，再交给 PG16 `pg_restore`；本机 PG15 的 pg_restore 不支持 PG16 archive 1.15，需用 PG16/pgvector 容器）：
   ```bash
   gpg --batch --pinentry-mode loopback --passphrase-fd 3 --decrypt \
     "$HOME/Library/Application Support/MindSafe/offsite-backups/daily/<文件>.dump.gpg" \
     3< <(security find-generic-password -a mindsafe -s mindsafe-offsite-backup -w) > /secure/path/restore.dump
   # 在隔离 PG16/pgvector 环境: pg_restore --no-owner --no-privileges --exit-on-error ...
   ```
4. **定时任务条件**：本机需开机联网且用户已登录（launchd 运行；若睡眠则唤醒后补跑；若 Keychain 锁定/断网则任务失败并写入日志，不影响服务器每日 02:00 备份与本地卷保留）。可查看 `offsite-backups/logs/launchd-*.err.log` 与 `offsite-backup.log`。
5. **真正的灾难恢复仍需你补一步**：当前加密备份与 Keychain 口令在同一台 Mac 上；若 Mac 丢失/损坏可能同时失去两者。**请把 Keychain 中口令另存到独立密码管理器/保险柜，并定期将 `offsite-backups/daily|keys` 中已加密文件复制到离线介质或其他异机位置**（复制密文本身风险低，口令不要与密文放在同一介质）。
6. **后续真实数据演练**：当前清库后无加密业务数据；正式有用户后，每月演练应额外用密钥备份解密至少一条 `v1:` 字段（如 `toc_family_accounts.phone`）验证可读，可后续增强脚本（本轮已校验密钥格式与数据库结构/计数）。

## 五、限制与未做项

- 本次仅覆盖 `ENCRYPTION_*` 配置与 DB dump；`.env` 其他密钥（JWT/LLM/短信等）与远端文件上传内容未纳入异机备份，如需可在后续扩展（需安全评估）。
- 本机 PG15 无法验证 PG16 dump 的解密后 `pg_restore --list`，因此恢复演练通过远端 `--network none` 隔离容器执行，且服务器侧 `backup.sh` 已先做完整性校验；离线总恢复时间未做压测。
- 未配置第三方云对象存储；本机为唯一异机端，需按 §四.5 自行复制离线介质。
- 未改生产服务/数据；本机只新增脚本、LaunchAgent、Keychain 与异机备份目录（无密钥明文落盘/打印）。
