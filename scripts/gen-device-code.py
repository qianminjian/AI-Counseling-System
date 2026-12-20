#!/usr/bin/env python3
"""生成/校验 11 位设备短码（与后端 DeviceCodeUtil 单点规则一致，CFG-005 / doing/101 HW-011）。

规则：10 位 base32 内容（SN 的 SHA-256 前 50 bit，剔除 I/O/0/1）+ 1 位 Luhn mod-32 校验位。

用法：
  python3 scripts/gen-device-code.py --sn BOBO-TEST-0001
  python3 scripts/gen-device-code.py --verify YP8USPR2Q3F
  python3 scripts/gen-device-code.py --self-test
"""
from __future__ import annotations

import argparse
import hashlib
import sys

ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
CODE_LENGTH = 11
PAYLOAD_LENGTH = 10


def check_digit(payload: str) -> str:
    total = 0
    for i in range(len(payload) - 1, -1, -1):
        value = ALPHABET.index(payload[i])
        pos_from_right_in_full = (len(payload) - i) + 1  # 校验位占 posFromRight=1
        if pos_from_right_in_full % 2 == 0:
            value = (value * 2) % 32
        total += value
    return ALPHABET[(32 - (total % 32)) % 32]


def generate(sn: str) -> str:
    digest = hashlib.sha256(sn.encode("utf-8")).digest()
    acc = 0
    bits = 0
    out = []
    for b in digest:
        acc = (acc << 8) | b
        bits += 8
        while bits >= 5 and len(out) < PAYLOAD_LENGTH:
            out.append(ALPHABET[(acc >> (bits - 5)) & 0x1F])
            bits -= 5
        if len(out) >= PAYLOAD_LENGTH:
            break
    payload = "".join(out)
    return payload + check_digit(payload)


def is_valid(code: str) -> bool:
    if not code or len(code) != CODE_LENGTH:
        return False
    for ch in code[:PAYLOAD_LENGTH]:
        if ch not in ALPHABET:
            return False
    if any(ch not in ALPHABET for ch in code):
        return False
    total = 0
    for i in range(len(code) - 1, -1, -1):
        value = ALPHABET.index(code[i])
        pos_from_right = len(code) - i
        if pos_from_right % 2 == 0:
            value = (value * 2) % 32
        total += value
    return total % 32 == 0


VECTORS = {
    "BB-2026-000123": "ZC5U6KCFSJN",
    "BB-2026-000456": "PJSJA9UYANR",
    "BOBO-TEST-0001": "YP8USPR2Q3F",
}


def self_test() -> int:
    failures = 0
    for sn, expected in VECTORS.items():
        actual = generate(sn)
        ok = actual == expected and is_valid(actual)
        print(f"{'✓' if ok else '✗'} {sn} -> {actual} (expected {expected})")
        if not ok:
            failures += 1
    bad_cases = [
        "", "ZC5U6KCFSJ", "ZC5U6KCFSJNQ", "ZC5U6KCFSJO", "zc5u6kcfsjn",
        "AC5U6KCFSJN",  # tampered payload
    ]
    for bad in bad_cases:
        if is_valid(bad):
            print(f"✗ 非法短码被误判为合法: {bad!r}")
            failures += 1
    print("OK" if failures == 0 else f"FAILED: {failures}")
    return 0 if failures == 0 else 1


def main() -> int:
    parser = argparse.ArgumentParser(description="生成/校验 11 位设备短码（DeviceCodeUtil 同源规则）")
    parser.add_argument("--sn", help="出厂序列号（如 BOBO-TEST-0001）")
    parser.add_argument("--verify", metavar="CODE", help="校验设备短码是否合法")
    parser.add_argument("--self-test", action="store_true", help="运行内置测试向量")
    args = parser.parse_args()

    if args.self_test:
        return self_test()
    if args.verify is not None:
        if is_valid(args.verify):
            print(f"VALID {args.verify}")
            return 0
        print(f"INVALID {args.verify}")
        return 1
    if not args.sn:
        parser.error("需要 --sn（或 --verify / --self-test）")
    code = generate(args.sn)
    print(code)
    return 0


if __name__ == "__main__":
    sys.exit(main())
