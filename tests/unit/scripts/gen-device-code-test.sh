#!/usr/bin/env bash
# 设备短码生成脚本行为测试（doing/101 HW-011）
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../../.." && pwd)"
SCRIPT="$ROOT/scripts/gen-device-code.py"
PASS=0
FAIL=0
ok() { echo "  ✓ $1"; PASS=$((PASS + 1)); }
bad() { echo "  ✗ $1"; FAIL=$((FAIL + 1)); }

[ -x "$SCRIPT" ] && ok "脚本存在且可执行" || bad "脚本缺失或不可执行"

[ "$(python3 "$SCRIPT" --sn BB-2026-000123)" = "ZC5U6KCFSJN" ] && ok "已知向量1一致（Java DeviceCodeUtil）" || bad "向量1不一致"
[ "$(python3 "$SCRIPT" --sn BB-2026-000456)" = "PJSJA9UYANR" ] && ok "已知向量2一致" || bad "向量2不一致"
[ "$(python3 "$SCRIPT" --sn BOBO-TEST-0001)" = "YP8USPR2Q3F" ] && ok "已知向量3一致" || bad "向量3不一致"

python3 "$SCRIPT" --verify ZC5U6KCFSJN >/dev/null && ok "合法短码校验通过" || bad "合法短码应通过"
if python3 "$SCRIPT" --verify AC5U6KCFSJN >/dev/null 2>&1; then bad "篡改短码应失败"; else ok "篡改短码校验失败"; fi
if python3 "$SCRIPT" --verify zc5u6kcfsjn >/dev/null 2>&1; then bad "小写短码应失败"; else ok "小写短码校验失败"; fi
python3 "$SCRIPT" --self-test >/dev/null && ok "内置自检通过" || bad "内置自检失败"

echo "gen-device-code 测试结果：$PASS 通过 / $FAIL 失败"
[ "$FAIL" -eq 0 ]
