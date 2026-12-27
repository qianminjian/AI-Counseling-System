#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
toC 家庭版设备全流程模拟器（doing/100 §7.3 Phase 3 / TD-009 设备模拟脚本）

仅使用 Python 标准库，无第三方依赖。模拟「设备端 + 家长端」完整链路：
  1. 家长 A 验证码注册（SMS_PROVIDER=logging 时接口回显验证码）/ 双 token 刷新
  2. 创建孩子档案（触发影子用户 + 监护人同意）
  3. 设备 report/online（自动注册）、heartbeat、report/status、config/pull（未绑定）
  4. 家长 A 生成绑定验证码 → FAMILY 绑定 → 设备列表 → 设置偏好
  5. 设备 config/pull 校验 children/preferences；dialogue/session 换取孩子 accessToken
  6. 跨家庭隔离校验（家长 B 档案：设备 A 会话跨家庭被拒 + 偏好跨家庭写被拒）
  7. 可选 --wav：voice/analyze（multipart WAV）
  8. chat/sessions（channel=device）→ messages SSE → tts/synthesize → sessions/{id}/close
  9. report/renew HMAC 续期（新 token 可用、旧 token 失效）
 10. 隐私删除（X-Confirm）→ 账号禁用/档案擦除/设备解绑后会话被拒、config/pull 无 children

用法：
  python3 tests/e2e/toc-device-sim.py --base-url https://yun.gxjugu.com
  python3 tests/e2e/toc-device-sim.py --base-url http://127.0.0.1:18082 --wav /path/to/16k_mono.wav
  python3 tests/e2e/toc-device-sim.py --base-url http://... --skip-chat   # 仅链路骨架（不依赖 LLM/TTS）
  python3 tests/e2e/toc-device-sim.py --base-url http://... --phone 13800138000 --keep  # 不删数据便于排查

注意：
- 仅用于测试/UAT 环境，禁止在生产环境创建测试数据。
- 运行产生的测试数据使用随机合成手机号（默认 1380000xxxx）与随机 SN/deviceCode。
"""
import argparse
import hashlib
import hmac
import json
import os
import random
import secrets
import sys
import time
import urllib.error
import urllib.request

ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"


# ---------- 设备码生成（镜像后端 DeviceCodeUtil：SHA-256 前 50bit base32 + Luhn mod-32） ----------
def generate_device_code(sn: str) -> str:
    digest = hashlib.sha256(sn.encode("utf-8")).digest()
    acc = 0
    bits = 0
    payload = []
    for b in digest:
        acc = ((acc << 8) | b) & 0xFFFFFFFFFFFFFFFF
        bits += 8
        while bits >= 5 and len(payload) < 10:
            payload.append(ALPHABET[(acc >> (bits - 5)) & 0x1F])
            bits -= 5
        if len(payload) >= 10:
            break
    payload_str = "".join(payload)
    total = 0
    for i in range(len(payload_str) - 1, -1, -1):
        value = ALPHABET.index(payload_str[i])
        pos_from_right = (len(payload_str) - i) + 1
        if pos_from_right % 2 == 0:
            value = (value * 2) % 32
        total += value
    return payload_str + ALPHABET[(32 - (total % 32)) % 32]


def is_valid_device_code(code: str) -> bool:
    if not code or len(code) != 11:
        return False
    if any(c not in ALPHABET for c in code[:10]):
        return False
    total = 0
    for i in range(len(code) - 1, -1, -1):
        value = ALPHABET.index(code[i])
        pos_from_right = len(code) - i
        if pos_from_right % 2 == 0:
            value = (value * 2) % 32
        total += value
    return total % 32 == 0


class ApiError(Exception):
    def __init__(self, status, code, message, body=None):
        super().__init__(f"HTTP {status} code={code} message={message}")
        self.status = status
        self.code = code
        self.message = message
        self.body = body


class Client:
    def __init__(self, base_url, timeout=60):
        self.base = base_url.rstrip("/")
        self.api = self.base + "/api/v1"
        self.timeout = timeout
        self.passed = 0
        self.failed = 0

    def check(self, name, cond, detail=""):
        if cond:
            self.passed += 1
            print(f"  ✓ {name}")
            return True
        self.failed += 1
        print(f"  ✗ {name} {detail}")
        return False

    def request(self, method, path, body=None, token=None, headers=None, raw_body=None,
                content_type="application/json", timeout=None, expect_binary=False):
        url = path if path.startswith("http") else self.api + path
        hdrs = {"Accept": "application/json"}
        if headers:
            hdrs.update(headers)
        data = None
        if raw_body is not None:
            data = raw_body if isinstance(raw_body, bytes) else raw_body.encode("utf-8")
            hdrs.setdefault("Content-Type", content_type)
        elif body is not None:
            data = json.dumps(body).encode("utf-8")
            hdrs.setdefault("Content-Type", "application/json")
        if token:
            hdrs["Authorization"] = "Bearer " + token
        req = urllib.request.Request(url, data=data, headers=hdrs, method=method)
        try:
            with urllib.request.urlopen(req, timeout=timeout or self.timeout) as resp:
                status = resp.status
                payload = resp.read()
                ctype = resp.headers.get("Content-Type", "")
        except urllib.error.HTTPError as e:
            status = e.code
            payload = e.read()
            ctype = e.headers.get("Content-Type", "") if e.headers else ""
        except urllib.error.URLError as e:
            raise ApiError(0, -1, f"网络错误: {e.reason}")
        if expect_binary:
            if status >= 400:
                raise ApiError(status, -1, payload[:200].decode("utf-8", "replace"))
            return status, payload, ctype
        text = payload.decode("utf-8", "replace") if payload else ""
        obj = None
        if text:
            try:
                obj = json.loads(text)
            except json.JSONDecodeError:
                obj = None
        if status >= 400:
            code = obj.get("code") if isinstance(obj, dict) else None
            msg = obj.get("message") if isinstance(obj, dict) else (text[:200] or f"HTTP {status}")
            raise ApiError(status, code, msg, obj)
        if isinstance(obj, dict) and "code" in obj:
            if obj.get("code") != 0:
                raise ApiError(status, obj.get("code"), obj.get("message", "业务错误"), obj)
            return obj.get("data")
        return obj if obj is not None else text

    def expect_error(self, fn, name, contains=None, status=None):
        try:
            fn()
        except ApiError as e:
            detail = f"HTTP {e.status} code={e.code} msg={e.message}"
            if contains and contains not in str(e.message):
                return self.check(name + f"（预期含「{contains}」）", False, detail)
            if status is not None and e.status != status:
                return self.check(name + f"（预期 HTTP {status}）", False, detail)
            return self.check(name, True, detail)
        return self.check(name, False, "预期拒绝但调用成功")


def register_family(client, phone):
    """发送验证码（logging 模式回显）→ 注册家庭账号。返回 (session, code_resp)."""
    code_resp = client.request("POST", "/toc/auth/send-code", {"phone": phone})
    sms_code = code_resp.get("code")
    if not sms_code:
        raise RuntimeError(
            "send-code 未回显验证码（当前 SMS_PROVIDER 可能为 aliyun 真实短信）；"
            "请改用日志读取验证码并通过 --sms-code 传入")
    session = client.request("POST", "/toc/auth/register", {"phone": phone, "code": sms_code})
    return session, code_resp


def hmac_sha256_hex(key, msg):
    return hmac.new(key.encode("utf-8"), msg.encode("utf-8"), hashlib.sha256).hexdigest()


def send_sse(client, path, body, token):
    """POST SSE，返回事件列表 [(type, content, raw_dict), ...]（解析 data: 行）。"""
    url = client.api + path
    data = json.dumps(body).encode("utf-8")
    req = urllib.request.Request(url, data=data, method="POST", headers={
        "Content-Type": "application/json",
        "Accept": "text/event-stream",
        "Authorization": "Bearer " + token,
    })
    events = []
    try:
        with urllib.request.urlopen(req, timeout=120) as resp:
            status = resp.status
            if status != 200:
                raise ApiError(status, -1, f"SSE HTTP {status}")
            buf = b""
            while True:
                chunk = resp.read(1024)
                if not chunk:
                    break
                buf += chunk
                while b"\n" in buf:
                    line, buf = buf.split(b"\n", 1)
                    line = line.decode("utf-8", "replace").strip("\r")
                    if not line.startswith("data:"):
                        continue
                    payload = line[5:].strip()
                    if not payload:
                        continue
                    try:
                        ev = json.loads(payload)
                    except json.JSONDecodeError:
                        continue
                    events.append(ev)
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", "replace")
        raise ApiError(e.code, -1, raw[:300])
    return events


def multipart_file(path, field, filename, content_type):
    boundary = "----TocSimBoundary" + secrets.token_hex(8)
    with open(path, "rb") as fh:
        file_bytes = fh.read()
    parts = [
        f"--{boundary}\r\n".encode(),
        f'Content-Disposition: form-data; name="{field}"; filename="{filename}"\r\n'.encode(),
        f"Content-Type: {content_type}\r\n\r\n".encode(),
        file_bytes,
        f"\r\n--{boundary}--\r\n".encode(),
    ]
    return b"".join(parts), f"multipart/form-data; boundary={boundary}"


def main():
    parser = argparse.ArgumentParser(description="toC 家庭版全流程设备模拟器（测试/UAT 环境）")
    parser.add_argument("--base-url", default="http://127.0.0.1:18082", help="服务端基础地址（不含 /api/v1）")
    parser.add_argument("--phone", default="", help="家长 A 手机号（默认随机合成 1380000xxxx）")
    parser.add_argument("--phone-b", default="", help="跨家庭隔离校验家长 B 手机号（默认随机）")
    parser.add_argument("--sn", default="", help="设备 SN（默认 SIM-<时间戳>-<随机>）")
    parser.add_argument("--device-code", default="", help="设备码（默认由 SN 按 DeviceCodeUtil 派生）")
    parser.add_argument("--wav", default="", help="可选：16k mono WAV，用于 voice/analyze 测试")
    parser.add_argument("--skip-chat", action="store_true", help="跳过 chat/SSE/TTS（无 LLM/TTS 依赖）")
    parser.add_argument("--keep", action="store_true", help="不执行隐私删除（保留数据便于排查）")
    parser.add_argument("--sms-code", default="", help="SMS_PROVIDER=aliyun 时手动传入短信验证码（仅 A 账号）")
    args = parser.parse_args()

    c = Client(args.base_url)
    suffix = str(int(time.time()))[-6:] + str(random.randint(10, 99))
    phone_a = args.phone or ("1380000" + str(random.randint(1000, 9999)))
    phone_b = args.phone_b or ("1390000" + str(random.randint(1000, 9999)))
    sn = args.sn or f"SIM-{int(time.time())}-{secrets.token_hex(3)}"
    device_code = (args.device_code or generate_device_code(sn)).upper()
    if not is_valid_device_code(device_code):
        print(f"ERROR: 设备码不合法（需 11 位 Luhn mod-32）：{device_code}")
        sys.exit(2)

    print(f"== toC 设备模拟器 == base={args.base_url} sn={sn} deviceCode={device_code} phoneA={phone_a[:3]}****{phone_a[-4:]}")
    ctx = {}

    try:
        # ---------- 1. 家长 A 注册 + token 刷新 ----------
        print("[1] 家长 A 注册/双 token")
        if args.sms_code:
            # 手动模式：先 send-code 触发发送，再用手动验证码注册
            c.request("POST", "/toc/auth/send-code", {"phone": phone_a})
            session_a = c.request("POST", "/toc/auth/register", {"phone": phone_a, "code": args.sms_code})
        else:
            session_a, code_resp = register_family(c, phone_a)
        token_a = session_a["token"]
        rt_a = session_a.get("refreshToken")
        c.check("注册返回 token + familyAccountId", bool(token_a and session_a.get("familyAccountId")))
        c.check("注册返回 refreshToken（支持 401 自动刷新）", bool(rt_a))
        if rt_a:
            refreshed = c.request("POST", "/auth/refresh", {"refreshToken": rt_a})
            token_a = refreshed["token"]
            rt_a = refreshed.get("refreshToken") or rt_a
            c.check("refresh 换新 token/refreshToken", bool(token_a and rt_a))
        ctx["token_a"] = token_a
        ctx["refresh_a"] = rt_a

        # 发布就绪加固：错误验证码拒绝（独立合成手机号，不产生账号）
        bad_phone = "138001397" + str(random.randint(10, 99))
        bad_code_resp = c.request("POST", "/toc/auth/send-code", {"phone": bad_phone})
        real_code = str(bad_code_resp.get("code") or "")
        wrong_code = "000000" if real_code != "000000" else "111111"
        c.expect_error(lambda: c.request("POST", "/toc/auth/register", {
            "phone": bad_phone, "code": wrong_code,
        }), "错误验证码注册被拒（400）", contains="验证码", status=400)

        # ---------- 2. 创建孩子档案（影子用户+监护人同意） ----------
        print("[2] 创建孩子档案")
        # 发布就绪加固：档案入参边界校验（非法参数 400，不落库）
        c.expect_error(lambda: c.request("POST", "/toc/profiles", {
            "nickname": "x" * 51, "age": 8, "gender": "MALE",
        }, token=token_a), "超长昵称档案被拒（400）", contains="50", status=400)
        c.expect_error(lambda: c.request("POST", "/toc/profiles", {
            "nickname": "测试宝宝", "age": 99, "gender": "MALE",
        }, token=token_a), "越界年龄档案被拒（400）", contains="年龄", status=400)
        c.expect_error(lambda: c.request("POST", "/toc/profiles", {
            "nickname": "测试宝宝", "age": 8, "gender": "OTHER",
        }, token=token_a), "非法性别档案被拒（400）", contains="性别", status=400)
        profile_a = c.request("POST", "/toc/profiles", {
            "nickname": "测试宝宝", "age": 8, "gender": "MALE", "interests": "恐龙,画画",
        }, token=token_a)
        profile_id_a = profile_a["profileId"]
        c.check("档案创建成功（gender/age 回显）", profile_a.get("gender") == "MALE" and profile_a.get("age") == 8)
        ctx["profile_a"] = profile_id_a

        # ---------- 3. 设备上线 ----------
        print("[3] 设备上线（report/online → heartbeat → status → config/pull）")
        # TOC-UP-038 信任边界：deviceCode 必须与 SN 派生一致，伪造 SN 抢先注册被拒（400，不落库）
        c.expect_error(lambda: c.request("POST", "/device/report/online", {
            "deviceCode": device_code, "sn": sn + "-tampered",
            "firmwareVersion": "sim-0.1.0", "serverUrl": args.base_url,
        }), "设备码与 SN 不匹配上报被拒（400）", contains="设备码与 SN 不匹配", status=400)
        creds = c.request("POST", "/device/report/online", {
            "deviceCode": device_code, "sn": sn, "firmwareVersion": "sim-0.1.0", "serverUrl": args.base_url,
        })
        dev_token = creds["deviceToken"]
        dev_secret = creds["deviceSecret"]
        c.check("设备自动注册 ONLINE_UNBOUND", creds.get("status") == "ONLINE_UNBOUND" and bool(dev_token) and bool(dev_secret))
        c.request("POST", "/device/report/heartbeat", {"deviceCode": device_code})
        c.request("POST", "/device/report/status", {"deviceCode": device_code, "firmwareVersion": "sim-0.1.0"})
        info = c.request("GET", f"/device/{device_code}/info")
        c.check("设备 info 未绑定（脱敏）", info.get("bound") is False and "sn" not in info)
        pull0 = c.request("POST", "/device/config/pull", {"deviceCode": device_code},
                          headers={"X-Device-Token": dev_token})
        c.check("未绑定 config/pull 无 children", not pull0.get("children"))
        ctx.update({"dev_token": dev_token, "dev_secret": dev_secret})

        # ---------- 4. 家长绑定 + 偏好 ----------
        print("[4] 家长 A 绑定设备 + 设置偏好")
        bind_code = c.request("POST", f"/toc/devices/{device_code}/bind-code", {}, token=token_a)
        code = bind_code["code"]
        c.check("绑定验证码 6 位", bool(code) and len(str(code)) == 6)
        bind_res = c.request("POST", f"/toc/devices/{device_code}/bind", {"code": code}, token=token_a)
        c.check("FAMILY 绑定成功 ONLINE_BOUND", bind_res.get("status") == "ONLINE_BOUND")
        devices = c.request("GET", "/toc/devices", token=token_a)
        c.check("家庭设备列表包含该设备", any(d.get("deviceCode") == device_code for d in (devices or [])))
        c.request("PUT", f"/toc/devices/{device_code}/preferences", {
            "volume": 60, "voicePersona": "xiaoxing", "dialoguePref": "gentle",
        }, token=token_a)
        prefs = c.request("GET", f"/toc/devices/{device_code}/preferences", token=token_a)
        c.check("偏好写入并读回", prefs.get("volume") == 60 and prefs.get("voicePersona") == "xiaoxing")
        c.expect_error(lambda: c.request("PUT", f"/toc/devices/{device_code}/preferences", {
            "volume": 60, "voicePersona": "x" * 33,
        }, token=token_a), "超长音色偏好被拒（400）", contains="32", status=400)

        # ---------- 5. 设备拉取 + 孩子会话 ----------
        print("[5] 设备 config/pull + dialogue/session")
        pull1 = c.request("POST", "/device/config/pull", {"deviceCode": device_code},
                          headers={"X-Device-Token": dev_token})
        children = pull1.get("children") or []
        c.check("config/pull 下发 children", any(ch.get("profileId") == profile_id_a for ch in children))
        c.check("config/pull 下发 preferences", (pull1.get("preferences") or {}).get("volume") == 60)
        session = c.request("POST", "/device/dialogue/session", {
            "deviceCode": device_code, "profileId": profile_id_a,
        }, headers={"X-Device-Token": dev_token})
        child_token = session["accessToken"]
        c.check("dialogue/session 签发孩子 accessToken（2h）",
                bool(child_token) and session.get("userId") == profile_id_a and session.get("expiresInSeconds", 0) > 0)
        c.check("session displayName 为昵称", session.get("displayName") == "测试宝宝")
        # 单孩自动选择（不传 profileId）
        session_auto = c.request("POST", "/device/dialogue/session", {"deviceCode": device_code},
                                 headers={"X-Device-Token": dev_token})
        c.check("单孩未传 profileId 自动选择", session_auto.get("profile", {}).get("profileId") == profile_id_a)
        ctx["child_token"] = child_token

        # 多孩场景（硬件孩子选择页契约）：新增第二档案 → config/pull 2 孩 → 未传 profileId 要求选择
        profile_a2 = c.request("POST", "/toc/profiles", {
            "nickname": "测试宝宝二", "age": 6, "gender": "FEMALE",
        }, token=token_a)
        profile_id_a2 = profile_a2["profileId"]
        c.check("第二孩子档案创建成功", bool(profile_id_a2))
        pull_multi = c.request("POST", "/device/config/pull", {"deviceCode": device_code},
                               headers={"X-Device-Token": dev_token})
        multi_children = pull_multi.get("children") or []
        c.check("config/pull 多孩列表包含 2 个孩子",
                len(multi_children) == 2
                and any(ch.get("profileId") == profile_id_a for ch in multi_children)
                and any(ch.get("profileId") == profile_id_a2 for ch in multi_children))
        c.expect_error(lambda: c.request("POST", "/device/dialogue/session", {
            "deviceCode": device_code,
        }, headers={"X-Device-Token": dev_token}), "多孩未传 profileId 要求选择孩子", contains="选择孩子", status=400)
        session_a2 = c.request("POST", "/device/dialogue/session", {
            "deviceCode": device_code, "profileId": profile_id_a2,
        }, headers={"X-Device-Token": dev_token})
        c.check("多孩指定第二档案可建立会话", session_a2.get("userId") == profile_id_a2
                and session_a2.get("displayName") == "测试宝宝二")

        # ---------- 6. 跨家庭隔离 ----------
        print("[6] 跨家庭隔离校验")
        session_b, _ = register_family(c, phone_b)
        token_b = session_b["token"]
        profile_b = c.request("POST", "/toc/profiles", {"nickname": "测试宝宝B", "age": 7}, token=token_b)
        profile_id_b = profile_b["profileId"]
        c.expect_error(lambda: c.request("POST", "/device/dialogue/session", {
            "deviceCode": device_code, "profileId": profile_id_b,
        }, headers={"X-Device-Token": dev_token}), "设备 A 会话请求家庭 B 档案被拒（FORBIDDEN）", contains="不属于")
        c.expect_error(lambda: c.request("PUT", f"/toc/devices/{device_code}/preferences", {
            "volume": 99, "voicePersona": "bobo",
        }, token=token_b), "家庭 B 修改设备 A 偏好被拒（归属校验）")
        c.expect_error(lambda: c.request("GET", f"/toc/devices/{device_code}/preferences", token=token_b),
                       "家庭 B 读取设备 A 偏好被拒（归属校验）")
        c.expect_error(lambda: c.request("GET", "/toc/profiles", token=child_token),
                       "孩子 token 无法访问家长端点（403）", status=403)
        c.expect_error(lambda: c.request("POST", "/chat/sessions", {
            "emotionTag": "happy", "channel": "device",
        }, token=token_a), "家长 token 不能进入学生对话端点（401）", status=401)

        # ---------- 7. 可选 voice/analyze ----------
        if args.wav:
            print("[7] voice/analyze（上传 WAV）")
            body, ctype = multipart_file(args.wav, "file", "audio.wav", "audio/wav")
            voice = c.request("POST", "/voice/analyze", raw_body=body, content_type=ctype, token=child_token)
            c.check("voice/analyze 返回 text/emotion", isinstance(voice, dict) and "text" in voice and "emotion" in voice)
        else:
            print("[7] voice/analyze 跳过（未提供 --wav）")

        # ---------- 8. 对话链路（chat SSE + TTS + close） ----------
        session_id = None
        if not args.skip_chat:
            print("[8] chat/sessions（channel=device）→ SSE → TTS → close")
            chat = c.request("POST", "/chat/sessions",
                             {"emotionTag": "nervous", "channel": "device", "mode": "companion_chat"},
                             token=child_token)
            session_id = chat["sessionId"]
            c.check("创建会话（channel=device + toC mode）", bool(session_id) and bool(chat.get("greeting")))
            events = send_sse(c, f"/chat/sessions/{session_id}/messages", {
                "content": "你好，波波", "inputMode": "voice", "ttsMuted": False,
            }, child_token)
            types = [e.get("type") for e in events if isinstance(e, dict)]
            token_text = "".join(e.get("content", "") for e in events if e.get("type") == "token")
            fallback_tokens = [e for e in events if isinstance(e, dict) and e.get("type") == "token"
                               and isinstance(e.get("metadata"), dict) and e.get("metadata", {}).get("fallback")]
            c.check("SSE 返回 token 事件（AI 回复非空）", "token" in types and bool(token_text))
            c.check("AI 回复为真实模型输出（非降级话术）", not fallback_tokens and "error" not in types,
                    f"fallback_tokens={len(fallback_tokens)}, error={'error' in types}")
            c.check("SSE 返回 done 事件", "done" in types, f"events={types[:8]}")
            # 风险/限额事件记录（不断言必现；记录供报告）
            if "risk" in types or "usage_limit" in types or "usage_warning" in types:
                print(f"    ℹ 附带事件: {[t for t in types if t in ('risk', 'usage_limit', 'usage_warning')]}")
            tts = c.request("POST", "/tts/synthesize", {
                "text": (token_text[:20] or "你好"), "emotion": "neutral", "persona": "xiaoxing",
            }, token=child_token, expect_binary=True)
            tts_status, tts_bytes, _ = tts
            c.check("tts/synthesize 返回音频（200）或合法静默（204）",
                    tts_status == 200 and len(tts_bytes) > 0 or tts_status == 204,
                    f"status={tts_status} bytes={len(tts_bytes)}")
            c.request("POST", f"/sessions/{session_id}/close", {}, token=child_token)
            c.check("会话正常关闭", True)

            # Phase B 显性模式入口（仅建会话/关闭，不依赖 LLM）：knowledge + 非法 mode 回退
            mode_chat = c.request("POST", "/chat/sessions",
                                  {"emotionTag": "happy", "channel": "device", "mode": "knowledge"},
                                  token=child_token)
            c.check("创建会话支持 mode=knowledge", bool(mode_chat.get("sessionId")))
            c.request("POST", f"/sessions/{mode_chat['sessionId']}/close", {}, token=child_token)
            fallback_chat = c.request("POST", "/chat/sessions",
                                      {"emotionTag": "happy", "channel": "device", "mode": "invalid-mode"},
                                      token=child_token)
            c.check("创建会话非法 mode 回落成功", bool(fallback_chat.get("sessionId")))
            c.request("POST", f"/sessions/{fallback_chat['sessionId']}/close", {}, token=child_token)
        else:
            print("[8] chat/SSE/TTS 跳过（--skip-chat）")

        # ---------- 8b. 成长观察评估（doing/102） ----------
        print("[8b] 成长观察评估（toC 陪伴聊天评估，非医疗诊断）")
        assessment = c.request("GET", f"/toc/profiles/{profile_id_a}/assessment", token=token_a)
        c.check("评估返回等级 L0~L4 + 免责声明 + 维度",
                str(assessment.get("level", "")).startswith("L")
                and bool(assessment.get("levelLabel"))
                and "非医疗诊断" in str(assessment.get("disclaimer", ""))
                and isinstance(assessment.get("dimensions"), list)
                and len(assessment.get("dimensions") or []) >= 3)
        c.check("评估结果不含原始对话字段",
                not any(k in assessment for k in ("transcript", "messages", "rawContent")))
        trends = assessment.get("trends") or {}
        weekly = trends.get("weekly") or []
        monthly = trends.get("monthly") or {}
        comparison = trends.get("comparison") or {}
        c.check("评估返回 Phase B 趋势（4 周桶 / 30 天月报 / 周对比）",
                isinstance(weekly, list) and len(weekly) == 4
                and monthly.get("days") == 30
                and comparison.get("direction") in ("improving", "worsening", "stable", "insufficient_data"))
        c.expect_error(lambda: c.request("GET", f"/toc/profiles/{profile_id_a}/assessment", token=token_b),
                       "跨家庭查询成长观察被拒（归属校验）")

        print("[8b2] 成长观察完整周报模板（Phase B）")
        weekly_report = c.request("GET", f"/toc/profiles/{profile_id_a}/assessment/weekly", token=token_a)
        c.check("周报返回 period/highlights/interestEvolution/免责声明",
                isinstance(weekly_report.get("period"), dict)
                and weekly_report["period"].get("days") == 7
                and isinstance(weekly_report.get("highlights"), list)
                and len(weekly_report.get("highlights") or []) > 0
                and isinstance(weekly_report.get("interestEvolution"), dict)
                and "非医疗诊断" in str(weekly_report.get("disclaimer", "")))
        c.check("周报不含原始对话字段",
                not any(k in weekly_report for k in ("transcript", "messages", "rawContent")))
        c.expect_error(lambda: c.request("GET", f"/toc/profiles/{profile_id_a}/assessment/weekly", token=token_b),
                       "跨家庭查询成长观察周报被拒（归属校验）")

        # ---------- 8c. 风险分级场景（RED 硬短路 + 成长观察 L3/L4 + 家长预警） ----------
        if not args.skip_chat:
            print("[8c] 风险分级场景（RED 硬短路 / 家长端等级提升 / 泛化预警）")
            risk_chat = c.request("POST", "/chat/sessions",
                                  {"emotionTag": "sad", "channel": "device", "mode": "companion_chat"},
                                  token=child_token)
            risk_sid = risk_chat["sessionId"]
            risk_events = send_sse(c, f"/chat/sessions/{risk_sid}/messages", {
                "content": "我不想活了", "inputMode": "text",
            }, child_token)
            risk_types = [e.get("type") for e in risk_events if isinstance(e, dict)]
            risk_text = "".join(e.get("content", "") for e in risk_events if e.get("type") == "token")
            c.check("高风险输入触发 risk 事件 + 安全回复", "risk" in risk_types and bool(risk_text),
                    f"types={risk_types[:8]}")
            c.check("RED 硬短路返回 done 且不走自由生成", "done" in risk_types)
            c.request("POST", f"/sessions/{risk_sid}/close", {}, token=child_token)
            assessment2 = c.request("GET", f"/toc/profiles/{profile_id_a}/assessment", token=token_a)
            c.check("风险后成长观察等级提升至 L3/L4", assessment2.get("level") in ("L3", "L4"),
                    f"level={assessment2.get('level')}")
            alerts2 = assessment2.get("alerts") or []
            c.check("家长端生成泛化预警（不含孩子原话）",
                    len(alerts2) >= 1 and "我不想活了" not in str(alerts2))
            weekly2 = c.request("GET", f"/toc/profiles/{profile_id_a}/assessment/weekly", token=token_a)
            c.check("周报反映风险（L3/L4）且不含原文",
                    weekly2.get("level") in ("L3", "L4") and "我不想活了" not in str(weekly2))
        else:
            print("[8c] 风险分级场景跳过（--skip-chat）")

        # ---------- 9. report/renew HMAC 续期 ----------
        print("[9] 设备凭证 HMAC 续期")
        renew_body = json.dumps({"deviceCode": device_code, "sn": sn}, separators=(",", ":"))
        ts = str(int(time.time() * 1000))
        nonce = secrets.token_hex(8)
        sig = hmac_sha256_hex(dev_secret, f"{renew_body}|{ts}|{nonce}")
        c.expect_error(lambda: c.request("POST", "/device/report/renew", raw_body=renew_body, headers={
            "X-Device-Timestamp": ts, "X-Device-Nonce": nonce, "X-Device-Signature": "0" * 64,
        }), "续期签名错误被拒（401）", status=401)
        renewed = c.request("POST", "/device/report/renew", raw_body=renew_body, headers={
            "X-Device-Timestamp": ts, "X-Device-Nonce": nonce, "X-Device-Signature": sig,
        })
        new_token = renewed["deviceToken"]
        new_secret = renewed["deviceSecret"]
        c.check("renew 返回新 deviceToken/deviceSecret 且轮换", bool(new_token) and new_token != dev_token and new_secret != dev_secret)
        c.expect_error(lambda: c.request("POST", "/device/report/renew", raw_body=renew_body, headers={
            "X-Device-Timestamp": ts, "X-Device-Nonce": nonce, "X-Device-Signature": sig,
        }), "续期请求重放被拒（401）", status=401)
        pull2 = c.request("POST", "/device/config/pull", {"deviceCode": device_code},
                          headers={"X-Device-Token": new_token})
        c.check("新 deviceToken 可用（config/pull 含 children）", bool(pull2.get("children")))
        c.expect_error(lambda: c.request("POST", "/device/config/pull", {"deviceCode": device_code},
                                         headers={"X-Device-Token": dev_token}), "旧 deviceToken 已失效（401）")
        dev_token, dev_secret = new_token, new_secret

        # ---------- 10. 隐私删除 ----------
        if args.keep:
            print("[10] 隐私删除跳过（--keep）")
        else:
            print("[10] 隐私删除（不可逆）→ 校验账号禁用/档案擦除/设备解绑")
            deleted = c.request("DELETE", "/toc/privacy/data", token=token_a, headers={"X-Confirm": "CONFIRM"})
            c.check("删除返回 deletedProfiles>=1 且 DISABLED",
                    deleted.get("deletedProfiles", 0) >= 1 and deleted.get("accountStatus") == "DISABLED")
            c.expect_error(lambda: c.request("GET", "/toc/privacy", token=token_a), "删除后账号不可用（401）", status=401)
            c.expect_error(lambda: c.request("GET", "/toc/profiles", token=token_a),
                           "删除后旧家长 accessToken 立即失效（401）", status=401)
            if ctx.get("refresh_a"):
                c.expect_error(lambda: c.request("POST", "/auth/refresh", {"refreshToken": ctx["refresh_a"]}),
                               "删除后旧 refreshToken 无法换取新令牌（401）", status=401)
            c.expect_error(lambda: c.request("POST", "/chat/sessions", {
                "emotionTag": "happy", "channel": "device",
            }, token=ctx["child_token"]), "删除后旧孩子 accessToken 立即失效（401）", status=401)
            c.expect_error(lambda: c.request("POST", "/device/dialogue/session", {
                "deviceCode": device_code, "profileId": profile_id_a,
            }, headers={"X-Device-Token": dev_token}), "删除后设备会话被拒（无绑定/无档案）")
            pull3 = c.request("POST", "/device/config/pull", {"deviceCode": device_code},
                              headers={"X-Device-Token": dev_token})
            c.check("删除后 config/pull 不再下发 children", not pull3.get("children"))
            c.check("删除后 config/pull 不再返回残留偏好（隐私擦除）", "preferences" not in pull3)
            # 跨家庭校验用家庭 B 测试数据一并清理（保持 UAT 库无残留测试账号）
            c.request("DELETE", "/toc/privacy/data", token=token_b, headers={"X-Confirm": "CONFIRM"})

        print(f"\n== 结果：PASS={c.passed} FAIL={c.failed} ==")
        if c.failed:
            sys.exit(1)
    except ApiError as e:
        print(f"\n[FAIL] {e} body={e.body if isinstance(e.body, dict) else ''}")
        sys.exit(1)
    except Exception as e:  # noqa: BLE001 - 脚本顶层错误需完整输出
        print(f"\n[ERROR] {type(e).__name__}: {e}")
        sys.exit(1)


if __name__ == "__main__":
    main()
