#!/bin/bash
# MindSafe 异机加密备份恢复演练（OPS-BACKUP-001 / DOC-178）
# 功能：读取本机异机加密备份（最新 DB dump + 最新密钥配置），解密后经 SSH 管道送入远端离线隔离
#       pgvector/pgvector:pg16 临时容器（--network none）恢复，校验迁移版本与表计数，清理临时容器；
#       不落盘明文 dump，不打印密钥内容。
set -euo pipefail

export PATH="/opt/homebrew/bin:/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin"
umask 077

OFFSITE_DIR="${MINDSAFE_OFFSITE_DIR:-/Users/minjianq/Library/Application Support/MindSafe/offsite-backups}"
SSH_KEY="${MINDSAFE_SSH_KEY:-$HOME/.ssh/mindsafe_deploy}"
REMOTE_HOST="${MINDSAFE_REMOTE_HOST:-mindsafe@116.8.109.229}"
KEYCHAIN_SERVICE="${MINDSAFE_BACKUP_KEYCHAIN_SERVICE:-mindsafe-offsite-backup}"
KEYCHAIN_ACCOUNT="${MINDSAFE_BACKUP_KEYCHAIN_ACCOUNT:-mindsafe}"
SSH_BASE=(ssh -o BatchMode=yes -o ConnectTimeout=15 -o ServerAliveInterval=15 -i "$SSH_KEY" "$REMOTE_HOST")
GPG_COMMON=(gpg --batch --yes --pinentry-mode loopback --passphrase-fd 3)

LOG="$OFFSITE_DIR/logs/restore-drill.log"
log() { echo "[$(date '+%Y-%m-%d %H:%M:%S')] $*" | tee -a "$LOG" >/dev/null; }

if ! PASS="$(security find-generic-password -a "$KEYCHAIN_ACCOUNT" -s "$KEYCHAIN_SERVICE" -w 2>/dev/null)"; then
  log "ERROR: 无法读取备份口令"
  exit 1
fi
NAME="mindsafe-offsite-drill-$(date +%s)-$$"
DBPASS="$(openssl rand -hex 16)"
cleanup() {
  "${SSH_BASE[@]}" "docker rm -f '$NAME' >/dev/null 2>&1 || true" >/dev/null 2>&1 || true
  unset PASS || true
}
trap cleanup EXIT

DUMP="$(ls -1t "$OFFSITE_DIR/daily"/mindsafe_*.dump.gpg 2>/dev/null | head -1 || true)"
KEY="$(ls -1t "$OFFSITE_DIR/keys"/encryption-env-*.env.gpg 2>/dev/null | head -1 || true)"
if [ -z "$DUMP" ] || [ -z "$KEY" ]; then log "ERROR: 未找到完整的加密备份（dump/key）"; exit 1; fi
DUMP_BASE="$(basename "$DUMP" .gpg)"
MANIFEST="$OFFSITE_DIR/manifests/${DUMP_BASE}.manifest.txt"
log "恢复演练开始: dump=$DUMP_BASE key=$(basename "$KEY")"

# 1) 密钥配置备份可解密且格式合法
if ! "${GPG_COMMON[@]}" --decrypt "$KEY" 3< <(printf '%s' "$PASS") | python3 -c '
import base64, sys
lines = {}
for line in sys.stdin.read().splitlines():
    if "=" in line:
        k, v = line.split("=", 1)
        lines[k] = v.strip()
assert lines.get("ENCRYPTION_ENABLED") == "true"
key = lines.get("ENCRYPTION_KEY", "")
assert key and len(base64.b64decode(key, validate=True)) == 32
ver = lines.get("ENCRYPTION_KEY_VERSION", "1")
assert ver.isdigit() and int(ver) >= 1
prev = lines.get("ENCRYPTION_PREVIOUS_KEYS", "")
for entry in [e for e in prev.split(",") if e.strip()]:
    parts = entry.strip().split(":", 1)
    assert len(parts) == 2 and parts[0].strip().isdigit()
    assert len(base64.b64decode(parts[1].strip(), validate=True)) == 32
print("KEY_ENV_OK")
'; then
  log "ERROR: 密钥配置备份解密/校验失败"
  exit 1
fi

# 2) 启动远端离线隔离恢复容器（不拉取镜像；网络 none）
CID="$("${SSH_BASE[@]}" "docker run -d --rm --network none --name '$NAME' -e POSTGRES_PASSWORD='$DBPASS' -e POSTGRES_DB=mindsafe_drill pgvector/pgvector:pg16")"
if [ -z "$CID" ]; then log "ERROR: 启动恢复演练容器失败"; exit 1; fi
READY=0
for _ in $(seq 1 45); do
  if "${SSH_BASE[@]}" "docker exec '$NAME' pg_isready -U postgres -d mindsafe_drill >/dev/null 2>&1"; then READY=1; break; fi
  sleep 1
done
if [ "$READY" != "1" ]; then log "ERROR: 恢复演练容器未就绪"; exit 1; fi

# 3) 解密流经 SSH 管道写入容器（不在本机或远端磁盘落明文）
if ! "${GPG_COMMON[@]}" --decrypt "$DUMP" 3< <(printf '%s' "$PASS") | "${SSH_BASE[@]}" "docker exec -i '$NAME' sh -c 'cat > /tmp/restore.dump'"; then
  log "ERROR: 解密传输 dump 失败"; exit 1;
fi

# 4) 离线恢复
if ! "${SSH_BASE[@]}" "docker exec '$NAME' pg_restore -U postgres -d mindsafe_drill --no-owner --no-privileges --exit-on-error /tmp/restore.dump" >/dev/null 2>&1; then
  log "ERROR: pg_restore 恢复失败"
  exit 1
fi
log "pg_restore 恢复成功"

# 5) 校验迁移版本与表计数
FLYWAY="$("${SSH_BASE[@]}" "docker exec '$NAME' psql -U postgres -d mindsafe_drill -Atc \"select coalesce((select version from public.flyway_schema_history order by installed_rank desc limit 1),'none')\"" 2>/dev/null || echo "ERR")"
COUNTS="$("${SSH_BASE[@]}" "docker exec '$NAME' psql -U postgres -d mindsafe_drill -At -F '|' -c \"select 'tenants',count(*) from public.tenants union all select 'users',count(*) from tenant_template.users union all select 'toc_family_accounts',count(*) from tenant_template.toc_family_accounts union all select 'toc_child_profiles',count(*) from tenant_template.toc_child_profiles union all select 'device',count(*) from tenant_template.device union all select 'encrypted_phone_rows',count(*) from tenant_template.toc_family_accounts where phone like 'v1:%';\"")"
if [ "$FLYWAY" = "ERR" ] || [ "$FLYWAY" = "none" ]; then log "ERROR: flyway_schema_history 校验失败"; exit 1; fi

DRILL_LOG="$OFFSITE_DIR/drills/restore-drill-$(date '+%Y%m%d_%H%M%S').log"
{
  echo "drill_at=$(date -u '+%Y-%m-%dT%H:%M:%SZ')"
  echo "dump=$DUMP_BASE"
  echo "key_backup=$(basename "$KEY")"
  echo "flyway_max_version=$FLYWAY"
  echo "restored_counts:"
  printf '%s\n' "$COUNTS" | sed 's/^/  /'
  if [ -f "$MANIFEST" ]; then
    echo "manifest_counts:"
    awk '/^counts:/{flag=1;next} /^[^ ]/{flag=0} flag{print}' "$MANIFEST"
  fi
  echo "result=PASS"
} > "$DRILL_LOG"
log "恢复演练通过: flyway=$FLYWAY counts=$(printf '%s' "$COUNTS" | tr '\n' ';') 明细=$DRILL_LOG"
