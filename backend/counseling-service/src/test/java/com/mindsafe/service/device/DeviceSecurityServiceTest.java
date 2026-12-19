package com.mindsafe.service.device;

import com.mindsafe.domain.entity.Device;
import com.mindsafe.domain.mapper.DeviceMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeviceSecurityServiceTest {

    private DeviceMapper deviceMapper;
    private DeviceSecurityService service;

    private final String deviceCode = "K7M2P9XW4AQ";

    @BeforeEach
    void setUp() {
        deviceMapper = mock(DeviceMapper.class);
        service = new DeviceSecurityService(deviceMapper, "OFF");
    }

    @Test
    @DisplayName("issueCredentials：生成 64 字符 secret + DVC_ 前缀 token")
    void issueCredentialsOk() {
        Device device = new Device();
        device.setDeviceId(java.util.UUID.randomUUID());
        device.setDeviceCode(deviceCode);
        when(deviceMapper.updateById(any(Device.class))).thenReturn(1);

        var creds = service.issueCredentials(device);
        assertThat(creds.token()).startsWith("DVC_" + deviceCode + "_");
        assertThat(creds.token().length()).isGreaterThan(20);
        assertThat(creds.expiresAt()).isPositive();
    }

    @Test
    @DisplayName("validateToken：合法 token 返回 true")
    void validateTokenOk() {
        Device device = new Device();
        device.setDeviceCode(deviceCode);
        String expectedToken = "DVC_" + deviceCode + "_" + DeviceSecurityService.sign("s", "s");
        device.setDeviceToken(expectedToken);
        when(deviceMapper.selectOne(any())).thenReturn(device);

        assertThat(service.validateToken(expectedToken, deviceCode)).isTrue();
    }

    @Test
    @DisplayName("validateToken：无效格式返回 false")
    void validateTokenInvalidFormat() {
        assertThat(service.validateToken("BAD_TOKEN", deviceCode)).isFalse();
        assertThat(service.validateToken(null, deviceCode)).isFalse();
    }

    @Test
    @DisplayName("generateSecret：返回 64 字符 hex（32 字节）")
    void generateSecretLength() {
        String secret = DeviceSecurityService.generateSecret();
        assertThat(secret).hasSize(64); // 32 bytes = 64 hex chars
    }

    @Test
    @DisplayName("sign：HMAC-SHA256 返回 64 字符 hex")
    void signReturns64Hex() {
        String sig = DeviceSecurityService.sign("test-data", "test-key");
        assertThat(sig).hasSize(64);
    }

    // ===== AUDIT-DEEP-001（2026-08-11）：过期校验 + 签名防篡改 =====

    @Test
    @DisplayName("新格式 token：签发后立即校验通过（code+exp+sig 全匹配）")
    void validateTokenNewFormatOk() {
        Device device = new Device();
        device.setDeviceId(java.util.UUID.randomUUID());
        device.setDeviceCode(deviceCode);
        when(deviceMapper.updateById(any(Device.class))).thenReturn(1);
        var creds = service.issueCredentials(device);

        // 从 updateById 捕获落库的 secret（issueCredentials 内部 update 对象）
        ArgumentCaptor<Device> captor = ArgumentCaptor.forClass(Device.class);
        verify(deviceMapper).updateById(captor.capture());
        String storedSecret = captor.getValue().getDeviceSecret();

        // 回读落库的 secret/token 后校验
        when(deviceMapper.selectOne(any())).thenAnswer(inv -> {
            Device d = new Device();
            d.setDeviceCode(deviceCode);
            d.setDeviceSecret(storedSecret);
            d.setDeviceToken(creds.token());
            return d;
        });
        assertThat(service.validateToken(creds.token(), deviceCode)).isTrue();
    }

    @Test
    @DisplayName("过期 token（exp 已过）→ false（AUDIT-DEEP-001 过期窗口）")
    void validateTokenExpired() {
        Device device = new Device();
        device.setDeviceCode(deviceCode);
        String secret = DeviceSecurityService.generateSecret();
        long expired = System.currentTimeMillis() - 1000; // 1 秒前过期
        String token = "DVC_" + deviceCode + "_" + expired + "_"
                + DeviceSecurityService.sign(deviceCode + "|" + expired, secret);
        device.setDeviceSecret(secret);
        device.setDeviceToken(token);
        when(deviceMapper.selectOne(any())).thenReturn(device);

        assertThat(service.validateToken(token, deviceCode)).isFalse();
    }

    @Test
    @DisplayName("篡改签名 → false（防篡改：签名重算比对）")
    void validateTokenTampered() {
        Device device = new Device();
        device.setDeviceCode(deviceCode);
        String secret = DeviceSecurityService.generateSecret();
        long exp = System.currentTimeMillis() + 60_000;
        String token = "DVC_" + deviceCode + "_" + exp + "_"
                + DeviceSecurityService.sign(deviceCode + "|" + exp, secret);
        device.setDeviceSecret(secret);
        device.setDeviceToken(token);
        when(deviceMapper.selectOne(any())).thenReturn(device);

        String tampered = "DVC_" + deviceCode + "_" + exp + "_" + "0".repeat(64);
        assertThat(service.validateToken(tampered, deviceCode)).isFalse();
    }

    @Test
    @DisplayName("旧 3 段格式 token → 等值比较回退兼容（P3-4，已上线设备命中分支）")
    void validateTokenLegacyThreePart() {
        Device device = new Device();
        device.setDeviceCode(deviceCode);
        String legacyToken = "DVC_" + deviceCode + "_" + DeviceSecurityService.sign("s", "s");
        device.setDeviceToken(legacyToken);
        when(deviceMapper.selectOne(any())).thenReturn(device);

        assertThat(service.validateToken(legacyToken, deviceCode)).isTrue();
        // 不同 token 等值比较失败
        assertThat(service.validateToken("DVC_" + deviceCode + "_other", deviceCode)).isFalse();
    }

    @Test
    @DisplayName("deviceCode 不匹配 → false（防跨设备 token 复用）")
    void validateTokenWrongDevice() {
        Device device = new Device();
        device.setDeviceCode(deviceCode);
        String secret = DeviceSecurityService.generateSecret();
        long exp = System.currentTimeMillis() + 60_000;
        String token = "DVC_" + deviceCode + "_" + exp + "_"
                + DeviceSecurityService.sign(deviceCode + "|" + exp, secret);
        device.setDeviceSecret(secret);
        device.setDeviceToken(token);
        when(deviceMapper.selectOne(any())).thenReturn(device);

        assertThat(service.validateToken(token, "OTHER_CODE00")).isFalse();
    }

    // ===== B-04（2026-08-14）：请求体 HMAC 签名校验 =====

    private String signBody(String body, String ts, String nonce, String secret) {
        return DeviceSecurityService.sign(body + "|" + ts + "|" + nonce, secret);
    }

    @Test
    @DisplayName("B-04 verifyRequestSignature：合法签名通过（HMAC-SHA256(body|ts|nonce, secret)）")
    void verifySignatureOk() {
        Device device = new Device();
        device.setDeviceCode(deviceCode);
        device.setDeviceSecret("0123456789abcdef0123456789abcdef");
        when(deviceMapper.selectOne(any())).thenReturn(device);

        String body = "{\"deviceCode\":\"" + deviceCode + "\"}";
        String ts = String.valueOf(System.currentTimeMillis());
        String nonce = "n1";
        String sig = signBody(body, ts, nonce, device.getDeviceSecret());

        assertThat(service.verifyRequestSignature(deviceCode, body, ts, nonce, sig)).isTrue();
    }

    @Test
    @DisplayName("B-04 verifyRequestSignature：body 篡改 → false（防篡改）")
    void verifySignatureBodyTampered() {
        Device device = new Device();
        device.setDeviceCode(deviceCode);
        device.setDeviceSecret("0123456789abcdef0123456789abcdef");
        when(deviceMapper.selectOne(any())).thenReturn(device);

        String ts = String.valueOf(System.currentTimeMillis());
        String nonce = "n1";
        String sig = signBody("{\"deviceCode\":\"X\"}", ts, nonce, device.getDeviceSecret());

        assertThat(service.verifyRequestSignature(deviceCode, "{\"deviceCode\":\"" + deviceCode + "\"}", ts, nonce, sig)).isFalse();
    }

    @Test
    @DisplayName("B-04 verifyRequestSignature：时间戳超出 ±5min 窗口 → false（防重放）")
    void verifySignatureTimestampExpired() {
        Device device = new Device();
        device.setDeviceCode(deviceCode);
        device.setDeviceSecret("0123456789abcdef0123456789abcdef");
        when(deviceMapper.selectOne(any())).thenReturn(device);

        String body = "{\"deviceCode\":\"" + deviceCode + "\"}";
        String oldTs = String.valueOf(System.currentTimeMillis() - 10 * 60 * 1000L);
        String nonce = "n1";
        String sig = signBody(body, oldTs, nonce, device.getDeviceSecret());

        assertThat(service.verifyRequestSignature(deviceCode, body, oldTs, nonce, sig)).isFalse();
    }

    @Test
    @DisplayName("B-04 enforceSignature：OFF 模式跳过（固件未就绪默认，兼容现状）")
    void enforceOffSkips() {
        DeviceSecurityService offService = new DeviceSecurityService(deviceMapper, "OFF");
        assertThat(offService.enforceSignature(deviceCode, "{}", null, null, null)).isTrue();
    }

    @Test
    @DisplayName("B-04 enforceSignature：LOG 模式无签名放行（暴露未签名设备）")
    void enforceLogAllowsUnsigned() {
        DeviceSecurityService logService = new DeviceSecurityService(deviceMapper, "LOG");
        assertThat(logService.enforceSignature(deviceCode, "{}", null, null, null)).isTrue();
    }

    @Test
    @DisplayName("B-04 enforceSignature：LOG 模式有签名必验，失败拒绝")
    void enforceLogRejectsBadSignature() {
        Device device = new Device();
        device.setDeviceCode(deviceCode);
        device.setDeviceSecret("0123456789abcdef0123456789abcdef");
        when(deviceMapper.selectOne(any())).thenReturn(device);

        DeviceSecurityService logService = new DeviceSecurityService(deviceMapper, "LOG");
        String ts = String.valueOf(System.currentTimeMillis());
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                logService.enforceSignature(deviceCode, "{\"deviceCode\":\"" + deviceCode + "\"}", ts, "n1", "bad-sig"))
                .isInstanceOf(com.mindsafe.common.exception.BizException.class);
    }

    @Test
    @DisplayName("B-04 enforceSignature：ENFORCE 模式无签名拒绝（固件就绪后启用）")
    void enforceRejectsUnsigned() {
        DeviceSecurityService enforceService = new DeviceSecurityService(deviceMapper, "ENFORCE");
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                enforceService.enforceSignature(deviceCode, "{}", null, null, null))
                .isInstanceOf(com.mindsafe.common.exception.BizException.class);
    }

    @Test
    @DisplayName("B-04 issueCredentials：返回 secret（固件 HMAC 签名密钥下发）")
    void issueCredentialsIncludesSecret() {
        Device device = new Device();
        device.setDeviceId(java.util.UUID.randomUUID());
        device.setDeviceCode(deviceCode);
        when(deviceMapper.updateById(any(Device.class))).thenReturn(1);

        var creds = service.issueCredentials(device);
        assertThat(creds.secret()).hasSize(64); // SHA-256 hex = 64 字符
    }

    // ===== 发布就绪加固（2026-12-20）：nonce 防重放 =====

    @SuppressWarnings("unchecked")
    @Test
    @DisplayName("verifyRequestSignature：同一 deviceCode+nonce 仅首次通过，重放被拒绝")
    void verifySignatureNonceReplayRejected() {
        Device device = new Device();
        device.setDeviceCode(deviceCode);
        device.setDeviceSecret("0123456789abcdef0123456789abcdef");
        when(deviceMapper.selectOne(any())).thenReturn(device);

        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(org.mockito.ArgumentMatchers.eq("device:nonce:" + deviceCode + ":n-replay"),
                org.mockito.ArgumentMatchers.eq("1"), org.mockito.ArgumentMatchers.any(Duration.class)))
                .thenReturn(true, false);
        DeviceSecurityService serviceWithRedis = new DeviceSecurityService(deviceMapper, "ENFORCE", redis);

        String body = "{\"deviceCode\":\"" + deviceCode + "\"}";
        String ts = String.valueOf(System.currentTimeMillis());
        String sig = signBody(body, ts, "n-replay", device.getDeviceSecret());

        assertThat(serviceWithRedis.verifyRequestSignature(deviceCode, body, ts, "n-replay", sig)).isTrue();
        assertThat(serviceWithRedis.verifyRequestSignature(deviceCode, body, ts, "n-replay", sig)).isFalse();
    }

    @SuppressWarnings("unchecked")
    @Test
    @DisplayName("verifyRequestSignature：Redis 异常 fail-open（不阻断设备联调）")
    void verifySignatureRedisFailureFailOpen() {
        Device device = new Device();
        device.setDeviceCode(deviceCode);
        device.setDeviceSecret("0123456789abcdef0123456789abcdef");
        when(deviceMapper.selectOne(any())).thenReturn(device);

        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(Duration.class))).thenThrow(new RuntimeException("redis down"));
        DeviceSecurityService serviceWithRedis = new DeviceSecurityService(deviceMapper, "LOG", redis);

        String body = "{\"deviceCode\":\"" + deviceCode + "\"}";
        String ts = String.valueOf(System.currentTimeMillis());
        String sig = signBody(body, ts, "n-fail", device.getDeviceSecret());

        assertThat(serviceWithRedis.verifyRequestSignature(deviceCode, body, ts, "n-fail", sig)).isTrue();
    }
}
