package com.mindsafe.service.device;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mindsafe.common.dto.ErrorCode;
import com.mindsafe.common.exception.BizException;
import com.mindsafe.domain.entity.Device;
import com.mindsafe.domain.mapper.DeviceMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;

/**
 * 设备安全服务（P0-1：report 通道签名鉴权基础设施）
 * <p>
 * 配网阶段（reportOnline）生成 device_secret（HMAC 密钥）并签发 device_token。
 * token 格式：{@code DVC_{deviceCode}_{expiresAtMillis}_{sig}}，
 * sig = HMAC-SHA256(secret, deviceCode + "|" + expiresAt)。
 * 校验（AUDIT-DEEP-001，2026-08-11）：格式解析 + 过期窗口（24h）+ 签名重算比对（防篡改/重放），
 * 旧 3 段格式（无 exp）回退等值比较兼容已签发设备。
 * 真实 HMAC-SHA256 请求签名+时间戳抗重放（固件侧请求体签名）待 NST-HW-02 二期对接后启用。
 */
@Service
public class DeviceSecurityService {

    private static final Logger log = LoggerFactory.getLogger(DeviceSecurityService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Duration TOKEN_TTL = Duration.ofHours(24);
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String TOKEN_PREFIX = "DVC_";

    /** 请求签名时间戳窗口（±5 分钟，防重放，B-04） */
    private static final long SIGNATURE_WINDOW_MS = 5 * 60 * 1000L;

    /** Nonce 防重放窗口（略大于时间戳窗口，确保窗口内同一 nonce 只能使用一次） */
    private static final Duration NONCE_TTL = Duration.ofMinutes(10);

    private static final String NONCE_KEY_PREFIX = "device:nonce:";

    private final DeviceMapper deviceMapper;

    /** 请求签名校验模式（B-04，2026-08-14）：OFF=跳过（固件未就绪默认）/ LOG=有签名必验、无签名放行+WARN / ENFORCE=强制 */
    private final String signatureMode;

    /** Nonce 防重放缓存（可选；Redis 异常 fail-open 并记告警，避免 Redis 故障阻断设备联调） */
    private final StringRedisTemplate redisTemplate;

    /**
     * Spring 装配构造器（包含 Redis nonce 防重放缓存）。
     */
    @Autowired
    public DeviceSecurityService(DeviceMapper deviceMapper,
                                 @Value("${mindsafe.device.signature-mode:OFF}") String signatureMode,
                                 StringRedisTemplate redisTemplate) {
        this.deviceMapper = deviceMapper;
        this.signatureMode = signatureMode == null ? "OFF" : signatureMode;
        this.redisTemplate = redisTemplate;
    }

    /**
     * 无 Redis 测试/兼容构造器（包私有，遵循 99-5 装配纪律：@Service 仅一个 public 构造器）：
     * 仅做时间戳窗口 + 常量时间 HMAC 校验（nonce 防重放跳过）。
     */
    DeviceSecurityService(DeviceMapper deviceMapper, String signatureMode) {
        this(deviceMapper, signatureMode, null);
    }

    /**
     * reportOnline 时调用：生成 device_secret + 签发 device_token（内嵌过期时间 + HMAC 签名）。
     * device_secret 落库备签名验证；device_token 返回给设备端供后续报告鉴权。
     */
    public DeviceSecurityCredentials issueCredentials(Device device) {
        String secret = generateSecret();
        long expiresAt = Instant.now().plus(TOKEN_TTL).toEpochMilli();
        String token = TOKEN_PREFIX + device.getDeviceCode() + "_" + expiresAt + "_"
                + sign(device.getDeviceCode() + "|" + expiresAt, secret);

        Device update = new Device();
        update.setDeviceId(device.getDeviceId());
        update.setDeviceSecret(secret);
        update.setDeviceToken(token);
        deviceMapper.updateById(update);

        return new DeviceSecurityCredentials(token, expiresAt, secret);
    }

    /**
     * 请求体 HMAC 签名校验（B-04，2026-08-14；固件签名规范见 frozen/73 §九）：
     * signature = HMAC-SHA256(secret, body + "|" + timestamp + "|" + nonce)（hex 小写）；
     * canonical body = 请求体原始字节（99-6 定稿：固件签名其实际发送的字节，
     * 与 record 重序列化无关——2026-08-14 从"JSON 字段序"修订）。
     * 校验：时间戳 ±5 分钟窗口（防重放）+ 常量时间重算比对（防篡改）。
     */
    public boolean verifyRequestSignature(String deviceCode, String body,
                                          String timestamp, String nonce, String signature) {
        if (deviceCode == null || body == null || timestamp == null || nonce == null || signature == null) {
            return false;
        }
        long ts;
        try {
            ts = Long.parseLong(timestamp);
        } catch (NumberFormatException e) {
            return false;
        }
        long now = Instant.now().toEpochMilli();
        if (Math.abs(now - ts) > SIGNATURE_WINDOW_MS) {
            return false; // 时间戳窗口外（防重放）
        }
        Device device = deviceMapper.selectOne(
                new LambdaQueryWrapper<Device>()
                        .eq(Device::getDeviceCode, deviceCode)
                        .last("LIMIT 1"));
        if (device == null || device.getDeviceSecret() == null) {
            return false;
        }
        String expected = sign(body + "|" + timestamp + "|" + nonce, device.getDeviceSecret());
        if (!constantTimeEquals(expected, signature)) {
            return false;
        }
        // 发布就绪加固（2026-12-20）：nonce 一次性消费，防 ±5 分钟窗口内捕获签名重放
        return consumeNonce(deviceCode, nonce);
    }

    /**
     * nonce 防重放：同一 deviceCode + nonce 在 10 分钟内只能成功校验一次。
     * Redis 异常 fail-open（记告警），避免缓存故障阻断设备心跳/续期。
     */
    private boolean consumeNonce(String deviceCode, String nonce) {
        if (redisTemplate == null) {
            return true;
        }
        String key = NONCE_KEY_PREFIX + deviceCode + ":" + nonce;
        try {
            Boolean first = redisTemplate.opsForValue().setIfAbsent(key, "1", NONCE_TTL);
            if (Boolean.FALSE.equals(first)) {
                log.warn("设备请求签名重放被拒绝（nonce 已使用）: deviceCode={}", deviceCode);
                return false;
            }
            return true;
        } catch (Exception e) {
            log.warn("设备 nonce 防重放缓存异常（fail-open 放行）: deviceCode={}, error={}",
                    deviceCode, e.getMessage());
            return true;
        }
    }

    /**
     * 按签名模式执行校验（渐进式启用，B-04）：OFF=跳过；LOG=有签名必验（失败拒绝）、
     * 无签名放行并 WARN（暴露未签名设备）；ENFORCE=强制（无签名或签名失败一律拒绝）。
     * 固件侧（NST-HW-02 二期）对接后切 ENFORCE。
     */
    public boolean enforceSignature(String deviceCode, String body,
                                    String timestamp, String nonce, String signature) {
        if ("OFF".equalsIgnoreCase(signatureMode)) {
            return true;
        }
        boolean hasSignature = signature != null && !signature.isBlank();
        if (hasSignature && !verifyRequestSignature(deviceCode, body, timestamp, nonce, signature)) {
            log.warn("设备请求签名校验失败（拒绝）: deviceCode={}, mode={}", deviceCode, signatureMode);
            throw new BizException(ErrorCode.UNAUTHORIZED, "设备请求签名校验失败");
        }
        if (!hasSignature && "ENFORCE".equalsIgnoreCase(signatureMode)) {
            log.warn("设备请求缺少签名（拒绝，ENFORCE）: deviceCode={}", deviceCode);
            throw new BizException(ErrorCode.UNAUTHORIZED, "设备请求缺少签名");
        }
        if (!hasSignature && "LOG".equalsIgnoreCase(signatureMode)) {
            log.warn("设备请求缺少签名（放行，LOG 模式）: deviceCode={}", deviceCode);
        }
        return true;
    }

    /**
     * 验证 device_token 有效性（AUDIT-DEEP-001）：格式 4 段（DVC_code_exp_sig）→
     * code 匹配 + 未过期（24h 窗口）+ 签名重算比对（防篡改/防重放）；
     * 旧 3 段格式（P0-1 早期签发）回退等值比较（兼容已上线设备，无过期语义）。
     */
    public boolean validateToken(String token, String deviceCode) {
        if (token == null || !token.startsWith(TOKEN_PREFIX)) {
            return false;
        }
        Device device = deviceMapper.selectOne(
                new LambdaQueryWrapper<Device>()
                        .eq(Device::getDeviceCode, deviceCode)
                        .last("LIMIT 1"));
        if (device == null || device.getDeviceToken() == null) {
            return false;
        }

        String[] parts = token.split("_", 4);
        if (parts.length == 4) {
            // 新格式：DVC_{code}_{exp}_{sig}
            if (!parts[1].equals(deviceCode)) {
                return false;
            }
            long expiresAt;
            try {
                expiresAt = Long.parseLong(parts[2]);
            } catch (NumberFormatException e) {
                return false;
            }
            if (Instant.now().toEpochMilli() > expiresAt) {
                return false; // 过期
            }
            if (device.getDeviceSecret() == null) {
                return false;
            }
            String expected = sign(deviceCode + "|" + expiresAt, device.getDeviceSecret());
            return constantTimeEquals(expected, parts[3]);
        }
        // 旧 3 段格式兼容：等值比较（P0-1 早期签发，无过期语义）
        return token.equals(device.getDeviceToken());
    }

    /** 常量时间比较（防时序攻击，AUDIT-DEEP-001） */
    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null || a.length() != b.length()) {
            return false;
        }
        int result = 0;
        for (int i = 0; i < a.length(); i++) {
            result |= a.charAt(i) ^ b.charAt(i);
        }
        return result == 0;
    }

    public static String generateSecret() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    public static String sign(String data, String key) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(key.getBytes(), HMAC_ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes()));
        } catch (Exception e) {
            throw new RuntimeException("HMAC 签名失败", e);
        }
    }

    /** 设备安全凭证：token（DVC_ JWT 语义）+ 过期时间 + HMAC 密钥（固件签名用，B-04 起下发） */
    public record DeviceSecurityCredentials(String token, long expiresAt, String secret) {}
}