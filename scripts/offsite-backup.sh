#!/bin/bash
# MindSafe 异机加密备份（OPS-BACKUP-001 / DOC-178）
# 功能：从生产服务器拉取最新已验证的每日 DB dump + 加密相关环境变量，使用 macOS Keychain 中的
#       备份口令通过 GPG AES256 对称加密后写入本机异机目录；不落盘明文 dump/密钥，不打印任何密钥内容。
# 运行：每日由 launchd 调度（deploy/launchd/com.mindsafe.offsite-backup.plist），也可手动执行。
set -euo pipefail

export PATH="/opt/homebrew/bin:/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin"
umask 077

PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OFFSITE_DIR="${MINDSAFE_OFFSITE_DIR:-/Users/minjianq/Library/Application Support/MindSafe/offsite-backups}"
SSH_KEY="${MINDSAFE_SSH_KEY:-$HOME/.ssh/mindsafe_deploy}"
REMOTE_HOST="${MINDSAFE_REMOTE_HOST:-mindsafe@116.8.109.229}"
KEYCHAIN_SERVICE="${MINDSAFE_BACKUP_KEYCHAIN_SERVICE:-mindsafe-offsite-backup}"
KEYCHAIN_ACCOUNT="${MINDSAFE_BACKUP_KEYCHAIN_ACCOUNT:-mindsafe}"
KEEP_DAILY="${MINDSAFE_OFFSITE_KEEP_DAILY:-14}"
KEEP_KEYS="${MINDSAFE_OFFSITE_KEEP_KEYS:-14}"
REMOTE_BACKUP_DIR="/guju/mindsafe/backups"
REMOTE_ENV="/guju/mindsafe/deploy/.env"

mkdir -p "$OFFSITE_DIR/daily" "$OFFSITE_DIR/keys" "$OFFSITE_DIR/manifests" "$OFFSITE_DIR/logs" "$OFFSITE_DIR/drills"
chmod 700 "$OFFSITE_DIR" "$OFFSITE_DIR/daily" "$OFFSITE_DIR/keys" "$OFFSITE_DIR/manifests" "$OFFSITE_DIR/logs" "$OFFSITE_DIR/drills" 2>/dev/null || true
LOG="$OFFSITE_DIR/logs/offsite-backup.log"
log() { echo "[$(date '+%Y-%m-%d %H:%M:%S')] $*" | tee -a "$LOG" >/dev/null; }

SSH_BASE=(ssh -o BatchMode=yes -o ConnectTimeout=15 -o ServerAliveInterval=15 -i "$SSH_KEY" "$REMOTE_HOST")
GPG_COMMON=(gpg --batch --yes --pinentry-mode loopback --passphrase-fd 3)

if ! PASS="$(security find-generic-password -a "$KEYCHAIN_ACCOUNT" -s "$KEYCHAIN_SERVICE" -w 2>/dev/null)"; then
  log "ERROR: 无法从 macOS Keychain 读取备份口令（service=$KEYCHAIN_SERVICE account=$KEYCHAIN_ACCOUNT）"
  exit 1
fi
unset PASS_SAFE 2>/dev/null || true
cleanup() { unset PASS || true; }
trap cleanup EXIT

log "开始异机加密备份 -> $OFFSITE_DIR"

# 1) 选择远端最新每日备份并要求 pg_restore --list 可读（服务器 backup.sh 已校验，二次确认）
REMOTE_DUMP="$("${SSH_BASE[@]}" "ls -t $REMOTE_BACKUP_DIR/daily/mindsafe_*.dump 2>/dev/null | head -1")" || {
  log "ERROR: 无法列出远端备份"; exit 1;
}
if [ -z "$REMOTE_DUMP" ]; then log "ERROR: 远端无可用每日备份"; exit 1; fi
BASE="$(basename "$REMOTE_DUMP")"
log "远端最新备份: $BASE"
if ! "${SSH_BASE[@]}" "docker run --rm -v mindsafe_dbbackups:/backups:ro pgvector/pgvector:pg16 pg_restore --list /backups/daily/$BASE >/dev/null 2>&1"; then
  log "ERROR: 远端备份完整性校验失败: $BASE"
  exit 1
fi
REMOTE_SHA="$("${SSH_BASE[@]}" "sha256sum '$REMOTE_DUMP' | awk '{print \$1}'")"
if [ -z "$REMOTE_SHA" ]; then log "ERROR: 无法获取远端备份 SHA-256"; exit 1; fi

# 2) 流式下载并加密（明文仅经管道，不落盘）
DEST="$OFFSITE_DIR/daily/${BASE}.gpg"
if [ ! -s "$DEST" ] || [ "${MINDSAFE_OFFSITE_FORCE:-0}" = "1" ]; then
  TMP="${DEST}.tmp.$$"
  if ! "${SSH_BASE[@]}" "cat '$REMOTE_DUMP'" | "${GPG_COMMON[@]}" --symmetric --cipher-algo AES256 \
        --s2k-digest-algo SHA512 --s2k-count 65011712 --output "$TMP" 3< <(printf '%s' "$PASS"); then
    rm -f "$TMP"
    log "ERROR: 下载或加密失败: $BASE"
    exit 1
  fi
  mv "$TMP" "$DEST"
  log "已加密保存 DB 备份: daily/${BASE}.gpg ($(stat -f '%z' "$DEST") bytes)"
else
  log "已存在离线加密 DB 备份，跳过重复下载: daily/${BASE}.gpg"
fi

# 3) 解密校验与远端原文 SHA-256 一致（不落盘）
LOCAL_SHA="$("${GPG_COMMON[@]}" --decrypt "$DEST" 3< <(printf '%s' "$PASS") | shasum -a 256 | awk '{print $1}')"
if [ "$LOCAL_SHA" != "$REMOTE_SHA" ]; then
  log "ERROR: 加密备份解密 SHA-256 与远端不一致"
  exit 1
fi
log "解密 SHA-256 校验一致: $REMOTE_SHA"

# 4) 加密相关环境变量备份（仅 4 个 ENCRYPTION_* 键，流式加密，不落盘明文）
KEY_TS="$(date '+%Y%m%d_%H%M%S')"
KEY_DEST="$OFFSITE_DIR/keys/encryption-env-${KEY_TS}.env.gpg"
KEY_TMP="${KEY_DEST}.tmp.$$"
if ! "${SSH_BASE[@]}" "grep -E '^(ENCRYPTION_ENABLED|ENCRYPTION_KEY|ENCRYPTION_KEY_VERSION|ENCRYPTION_PREVIOUS_KEYS)=' '$REMOTE_ENV'" \
      | "${GPG_COMMON[@]}" --symmetric --cipher-algo AES256 --s2k-digest-algo SHA512 --s2k-count 65011712 \
        --output "$KEY_TMP" 3< <(printf '%s' "$PASS"); then
  rm -f "$KEY_TMP"
  log "ERROR: 加密环境变量备份失败"
  exit 1
fi
mv "$KEY_TMP" "$KEY_DEST"

if ! "${GPG_COMMON[@]}" --decrypt "$KEY_DEST" 3< <(printf '%s' "$PASS") | python3 -c '
import base64, sys
lines = {}
for line in sys.stdin.read().splitlines():
    if "=" in line:
        k, v = line.split("=", 1)
        lines[k] = v.strip()
assert lines.get("ENCRYPTION_ENABLED") == "true", "ENCRYPTION_ENABLED not true"
key = lines.get("ENCRYPTION_KEY", "")
assert key and len(base64.b64decode(key, validate=True)) == 32, "ENCRYPTION_KEY invalid"
ver = lines.get("ENCRYPTION_KEY_VERSION", "1")
assert ver.isdigit() and int(ver) >= 1, "invalid key version"
prev = lines.get("ENCRYPTION_PREVIOUS_KEYS", "")
for entry in [e for e in prev.split(",") if e.strip()]:
    parts = entry.strip().split(":", 1)
    assert len(parts) == 2 and parts[0].strip().isdigit(), "invalid previous key entry"
    assert len(base64.b64decode(parts[1].strip(), validate=True)) == 32, "previous key invalid"
print("KEY_ENV_OK")
'; then
  rm -f "$KEY_DEST"
  log "ERROR: 加密环境变量备份校验失败"
  exit 1
fi
log "已加密保存密钥配置（4 个 ENCRYPTION_* 键）: keys/$(basename "$KEY_DEST")"

# 5) 记录不含密钥的清单（远端 dump 名/SHA-256、表计数快照）
COUNTS="$("${SSH_BASE[@]}" "docker exec mindsafe-pg psql -U mindsafe -d mindsafe -At -F '|' -c \"select 'tenants',count(*) from public.tenants union all select 'users',count(*) from tenant_template.users union all select 'toc_family_accounts',count(*) from tenant_template.toc_family_accounts union all select 'toc_child_profiles',count(*) from tenant_template.toc_child_profiles union all select 'device',count(*) from tenant_template.device;\"")" || {
  log "ERROR: 读取远端计数快照失败"; exit 1;
}
MANIFEST="$OFFSITE_DIR/manifests/${BASE}.manifest.txt"
MANIFEST_TMP="${MANIFEST}.tmp.$$"
{
  echo "remote_dump=$REMOTE_DUMP"
  echo "dump_sha256=$REMOTE_SHA"
  echo "key_backup=$(basename "$KEY_DEST")"
  echo "created_at_utc=$(date -u '+%Y-%m-%dT%H:%M:%SZ')"
  echo "counts:"
  printf '%s\n' "$COUNTS" | sed 's/^/  /'
} > "$MANIFEST_TMP"
mv "$MANIFEST_TMP" "$MANIFEST"
log "已保存清单: manifests/$(basename "$MANIFEST")"

# 6) 清理过期文件（仅本目录内本轮维护的加密备份）
if [ "$KEEP_DAILY" -gt 0 ] 2>/dev/null; then
  ls -1t "$OFFSITE_DIR/daily"/mindsafe_*.dump.gpg 2>/dev/null | awk -v keep="$KEEP_DAILY" 'NR>keep' | while IFS= read -r f; do
    rm -f "$f"; log "清理过期日备份: $(basename "$f")"
  done
fi
if [ "$KEEP_KEYS" -gt 0 ] 2>/dev/null; then
  ls -1t "$OFFSITE_DIR/keys"/encryption-env-*.env.gpg 2>/dev/null | awk -v keep="$KEEP_KEYS" 'NR>keep' | while IFS= read -r f; do
    rm -f "$f"; log "清理过期密钥备份: $(basename "$f")"
  done
fi

log "异机加密备份完成"
