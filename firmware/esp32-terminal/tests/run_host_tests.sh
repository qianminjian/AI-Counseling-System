#!/usr/bin/env bash
# ESP32-S3 固件纯 C 模块宿主机单测（无需 ESP-IDF；doing/100 §7.1 / doing/101 HW-001~007）
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
OUT_DIR="$(mktemp -d)"
trap 'rm -rf "$OUT_DIR"' EXIT

CC_BIN="${CC:-cc}"
CFLAGS=(-std=c11 -Wall -Wextra -Werror -O2 -g -fsanitize=address,undefined -I"$ROOT_DIR/main")

"$CC_BIN" "${CFLAGS[@]}" \
  "$ROOT_DIR/tests/host/test_host.c" \
  "$ROOT_DIR/main/sentence_splitter.c" \
  "$ROOT_DIR/main/protocol_utils.c" \
  "$ROOT_DIR/main/sse_parser.c" \
  "$ROOT_DIR/main/wav.c" \
  -o "$OUT_DIR/host_test"

"$OUT_DIR/host_test"
