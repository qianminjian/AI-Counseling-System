package com.mindsafe.service.device;

import com.mindsafe.common.exception.BizException;
import com.mindsafe.domain.entity.Device;
import com.mindsafe.domain.entity.DeviceBindCode;
import com.mindsafe.domain.entity.DeviceBinding;
import com.mindsafe.domain.entity.DeviceOperation;
import com.mindsafe.domain.entity.TocChildProfile;
import com.mindsafe.domain.mapper.DeviceBindCodeMapper;
import com.mindsafe.domain.mapper.DeviceBindingMapper;
import com.mindsafe.domain.mapper.DeviceMapper;
import com.mindsafe.domain.mapper.DeviceOperationMapper;
import com.mindsafe.domain.mapper.TocChildProfileMapper;
import com.mindsafe.domain.util.DeviceCodeUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * DeviceService 测试（CFG-001/004，doing/84 §六）
 * <p>
 * 覆盖：首次上线自动注册、心跳、脱敏查询、在线判定（90s 阈值）、
 * 验证码会话（生成/校验/3 次锁定）、绑定/解绑状态机、配置拉取。
 */
class DeviceServiceTest {

    private DeviceMapper deviceMapper;
    private DeviceBindingMapper bindingMapper;
    private DeviceBindCodeMapper bindCodeMapper;
    private DeviceSecurityService securityService;
    private DeviceOperationMapper operationMapper;
    private TocChildProfileMapper tocChildProfileMapper;
    private DevicePreferenceService preferenceService;
    private DeviceService service;

    private final String deviceCode = DeviceCodeUtil.generate("BB-2026-000123");
    private final UUID deviceId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        deviceMapper = mock(DeviceMapper.class);
        bindingMapper = mock(DeviceBindingMapper.class);
        bindCodeMapper = mock(DeviceBindCodeMapper.class);
        securityService = mock(DeviceSecurityService.class);
        when(securityService.issueCredentials(any())).thenReturn(
                new DeviceSecurityService.DeviceSecurityCredentials("DVC_test_token_abc", 9999999999999L, "test-secret"));
        operationMapper = mock(DeviceOperationMapper.class);
        tocChildProfileMapper = mock(TocChildProfileMapper.class);
        preferenceService = mock(DevicePreferenceService.class);
        service = new DeviceService(deviceMapper, bindingMapper, bindCodeMapper,
                preferenceService, securityService, operationMapper, tocChildProfileMapper);
    }

    private Device unboundDevice() {
        Device d = new Device();
        d.setDeviceId(deviceId);
        d.setDeviceCode(deviceCode);
        d.setSn("BB-2026-000123");
        d.setDeviceType("desk_toy");
        d.setStatus(Device.STATUS_ONLINE_UNBOUND);
        d.setLastOnlineAt(Instant.now());
        return d;
    }

    // ===== reportOnline（AC-84-24 自动注册） =====

    @Test
    @DisplayName("首次上线自动注册：不存在则创建并置 ONLINE_UNBOUND")
    void reportOnlineRegistersNewDevice() {
        when(deviceMapper.selectOne(any())).thenReturn(null);
        when(deviceMapper.selectCount(any())).thenReturn(0L);
        when(deviceMapper.insertIfAbsent(any(Device.class))).thenReturn(1);

        Map<String, Object> result = service.reportOnline(deviceCode, "BB-2026-000123", "v0.1.0", "https://mindsafe.local", null);

        assertThat(result.get("status")).isEqualTo(Device.STATUS_ONLINE_UNBOUND);
        verify(deviceMapper).insertIfAbsent(any(Device.class));
    }

    @Test
    @DisplayName("已绑定设备回连上报保持 ONLINE_BOUND")
    void reportOnlineKeepsBoundStatus() {
        Device bound = unboundDevice();
        bound.setStatus(Device.STATUS_ONLINE_BOUND);
        when(deviceMapper.selectOne(any())).thenReturn(bound);
        when(securityService.validateToken(any(), any())).thenReturn(true);

        Map<String, Object> result = service.reportOnline(deviceCode, "BB-2026-000123", "v0.1.0", null, "DVC_VALID");

        assertThat(result.get("status")).isEqualTo(Device.STATUS_ONLINE_BOUND);
        verify(deviceMapper, never()).insertIfAbsent(any(Device.class));
    }

    @Test
    @DisplayName("TOC-054 并发首次上线插入冲突后锁定重读，无 token 按业务异常拒绝（不再撞唯一约束 500）")
    void reportOnlineConcurrentInsertConflictRequiresToken() {
        Device existing = unboundDevice();
        when(deviceMapper.selectOne(any())).thenReturn(null, existing);
        when(deviceMapper.selectCount(any())).thenReturn(0L);
        when(deviceMapper.insertIfAbsent(any(Device.class))).thenReturn(0);
        when(securityService.validateToken(null, deviceCode)).thenReturn(false);

        assertThatThrownBy(() -> service.reportOnline(deviceCode, "BB-2026-000123", "v1", "https://it.local", null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("token");
        verify(deviceMapper).insertIfAbsent(any(Device.class));
    }

    @Test
    @DisplayName("TOC-054 行锁内重读：状态未绑定但存在 ACTIVE 绑定 → 回写 ONLINE_BOUND")
    void reportOnlineKeepsBoundWhenActiveBindingExists() {
        Device stale = unboundDevice();
        when(deviceMapper.selectOne(any())).thenReturn(stale);
        when(bindingMapper.selectCount(any())).thenReturn(1L);
        when(securityService.validateToken("DVC_VALID", deviceCode)).thenReturn(true);

        Map<String, Object> result = service.reportOnline(deviceCode, "BB-2026-000123", "v2.0.0", null, "DVC_VALID");

        assertThat(result.get("status")).isEqualTo(Device.STATUS_ONLINE_BOUND);
        ArgumentCaptor<Device> captor = ArgumentCaptor.forClass(Device.class);
        verify(deviceMapper).updateById(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(Device.STATUS_ONLINE_BOUND);
    }

    @Test
    @DisplayName("TOC-054 reportOnline/createBindCode 声明 @Transactional（设备行锁生效前提）")
    void reportOnlineAndCreateBindCodeAreTransactional() throws Exception {
        assertThat(DeviceService.class.getMethod("reportOnline", String.class, String.class,
                String.class, String.class, String.class)
                .getAnnotation(org.springframework.transaction.annotation.Transactional.class)).isNotNull();
        assertThat(DeviceService.class.getMethod("createBindCode", String.class, String.class)
                .getAnnotation(org.springframework.transaction.annotation.Transactional.class)).isNotNull();
    }

    @Test
    @DisplayName("非法设备码上报被拒绝")
    void reportOnlineRejectsInvalidCode() {
        assertThatThrownBy(() -> service.reportOnline("BADCODE", "SN1", "v1", null, null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("设备码不合法");
    }

    @Test
    @DisplayName("SN 被占用时上报被拒绝（防串码）")
    void reportOnlineRejectsDuplicateSn() {
        when(deviceMapper.selectOne(any())).thenReturn(null);
        when(deviceMapper.selectCount(any())).thenReturn(1L);
        assertThatThrownBy(() -> service.reportOnline(deviceCode, "BB-2026-000123", "v1", null, null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("SN 已被其他设备码占用");
    }

    @Test
    @DisplayName("TOC-UP-038 首次上报要求 deviceCode 与 SN 派生一致（防抢先注册/串码）")
    void reportOnlineRejectsMismatchedSnAndDeviceCode() {
        assertThatThrownBy(() -> service.reportOnline(deviceCode, "OTHER-SN", "v1", null, null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("设备码与 SN 不匹配");
        verify(deviceMapper, never()).insert(any(Device.class));
        verify(deviceMapper, never()).selectOne(any());
    }

    @Test
    @DisplayName("TOC-UP-038 超长 SN 上报被拒绝（避免落库超列长 500）")
    void reportOnlineRejectsTooLongSn() {
        String longSn = "SN-" + "x".repeat(40);
        String code = DeviceCodeUtil.generate(longSn);
        assertThatThrownBy(() -> service.reportOnline(code, longSn, "v1", null, null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("SN");
        verify(deviceMapper, never()).insert(any(Device.class));
    }

    @Test
    @DisplayName("TOC-UP-038 已存在设备登记 SN 与上报 SN 不一致时拒绝")
    void reportOnlineRejectsExistingSnMismatch() {
        Device d = unboundDevice();
        d.setSn("LEGACY-OTHER-SN");
        when(deviceMapper.selectOne(any())).thenReturn(d);
        when(securityService.validateToken(any(), any())).thenReturn(true);
        assertThatThrownBy(() -> service.reportOnline(deviceCode, "BB-2026-000123", "v1", null, "DVC_VALID"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("SN");
        verify(deviceMapper, never()).updateById(any(Device.class));
    }

    // ===== 心跳与在线判定 =====

    @Test
    @DisplayName("心跳更新最近在线时间")
    void heartbeatUpdatesLastOnlineAt() {
        when(deviceMapper.selectOne(any())).thenReturn(unboundDevice());
        service.heartbeat(deviceCode);
        verify(deviceMapper).updateById(any(Device.class));
    }

    @Test
    @DisplayName("90s 内有心跳判定在线")
    void statusIsOnlineWithinHeartbeatWindow() {
        Device d = unboundDevice();
        d.setLastOnlineAt(Instant.now().minusSeconds(30));
        when(deviceMapper.selectOne(any())).thenReturn(d);

        Map<String, Object> status = service.getDeviceStatus(deviceCode);

        assertThat(status.get("online")).isEqualTo(true);
    }

    @Test
    @DisplayName("超 90s 无心跳判定离线")
    void statusIsOfflineAfterTimeout() {
        Device d = unboundDevice();
        d.setLastOnlineAt(Instant.now().minusSeconds(120));
        when(deviceMapper.selectOne(any())).thenReturn(d);

        Map<String, Object> status = service.getDeviceStatus(deviceCode);

        assertThat(status.get("online")).isEqualTo(false);
    }

    // ===== 脱敏查询 =====

    @Test
    @DisplayName("info 仅返回脱敏信息，不泄露 SN")
    void infoIsMasked() {
        when(deviceMapper.selectOne(any())).thenReturn(unboundDevice());
        Map<String, Object> info = service.getDeviceInfo(deviceCode);
        assertThat(info.get("codeTail")).isEqualTo(deviceCode.substring(deviceCode.length() - 4));
        assertThat(info).doesNotContainKey("sn");
    }

    // ===== 绑定验证码（AC-84-23/10/11/12） =====

    @Test
    @DisplayName("生成验证码：返回 6 位明文，库中存哈希")
    void createBindCodeReturnsPlainAndStoresHash() {
        when(deviceMapper.selectOne(any())).thenReturn(unboundDevice());
        when(bindingMapper.selectCount(any())).thenReturn(0L);

        Map<String, Object> result = service.createBindCode(deviceCode, "teacher-1");

        String plain = (String) result.get("code");
        assertThat(plain).matches("^\\d{6}$");
        assertThat(result.get("expiresAt")).isNotNull();
        verify(bindCodeMapper).insert(any(DeviceBindCode.class));
    }

    @Test
    @DisplayName("已绑定设备不能生成绑定码")
    void createBindCodeRejectedWhenBound() {
        Device bound = unboundDevice();
        bound.setStatus(Device.STATUS_ONLINE_BOUND);
        when(deviceMapper.selectOne(any())).thenReturn(bound);

        assertThatThrownBy(() -> service.createBindCode(deviceCode, "t"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已绑定");
    }

    @Test
    @DisplayName("绑定成功：建立 ACTIVE 绑定 + 设备 ONLINE_BOUND + 验证码作废")
    void bindSuccess() {
        Device d = unboundDevice();
        when(deviceMapper.selectOne(any())).thenReturn(d);
        when(bindingMapper.selectCount(any())).thenReturn(0L);

        DeviceBindCode code = new DeviceBindCode();
        code.setCodeId(UUID.randomUUID());
        code.setDeviceId(deviceId);
        code.setCodeHash(sha256("123456"));
        code.setExpiresAt(Instant.now().plusSeconds(300));
        code.setFailCount(0);
        when(bindCodeMapper.selectOne(any())).thenReturn(code);

        Map<String, Object> result = service.bind(deviceCode, DeviceBinding.BIND_TYPE_CLASS,
                UUID.randomUUID(), null, "123456", "teacher-1");

        assertThat(result.get("status")).isEqualTo(Device.STATUS_ONLINE_BOUND);
        verify(bindingMapper).insert(any(DeviceBinding.class));
        verify(bindCodeMapper).updateById(any(DeviceBindCode.class)); // used_at 置位
        verify(deviceMapper).updateById(any(Device.class));           // ONLINE_BOUND
    }

    @Test
    @DisplayName("验证码错误 3 次锁定 5 分钟")
    void bindLocksAfterThreeFailures() {
        Device d = unboundDevice();
        when(deviceMapper.selectOne(any())).thenReturn(d);
        when(bindingMapper.selectCount(any())).thenReturn(0L);

        DeviceBindCode code = new DeviceBindCode();
        code.setCodeId(UUID.randomUUID());
        code.setDeviceId(deviceId);
        code.setCodeHash(sha256("123456"));
        code.setExpiresAt(Instant.now().plusSeconds(300));
        code.setFailCount(2);
        when(bindCodeMapper.selectOne(any())).thenReturn(code);

        assertThatThrownBy(() -> service.bind(deviceCode, DeviceBinding.BIND_TYPE_CLASS,
                UUID.randomUUID(), null, "999999", "t"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已锁定");

        verify(bindCodeMapper).updateById(any(DeviceBindCode.class)); // fail_count=3 + locked_until
        verify(bindingMapper, never()).insert(any(DeviceBinding.class));
    }

    @Test
    @DisplayName("验证码过期拒绝绑定")
    void bindRejectsExpiredCode() {
        Device d = unboundDevice();
        when(deviceMapper.selectOne(any())).thenReturn(d);
        when(bindingMapper.selectCount(any())).thenReturn(0L);

        DeviceBindCode code = new DeviceBindCode();
        code.setCodeId(UUID.randomUUID());
        code.setDeviceId(deviceId);
        code.setCodeHash(sha256("123456"));
        code.setExpiresAt(Instant.now().minusSeconds(10));
        code.setFailCount(0);
        when(bindCodeMapper.selectOne(any())).thenReturn(code);

        assertThatThrownBy(() -> service.bind(deviceCode, DeviceBinding.BIND_TYPE_CLASS,
                UUID.randomUUID(), null, "123456", "t"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("过期");
    }

    // ===== 解绑 =====

    @Test
    @DisplayName("解绑：绑定置 UNBOUND，设备回 ONLINE_UNBOUND")
    void unbindFlowsBackToUnbound() {
        Device bound = unboundDevice();
        bound.setStatus(Device.STATUS_ONLINE_BOUND);
        when(deviceMapper.selectOne(any())).thenReturn(bound);

        DeviceBinding active = new DeviceBinding();
        active.setBindingId(UUID.randomUUID());
        active.setStatus(DeviceBinding.STATUS_ACTIVE);
        when(bindingMapper.selectList(any())).thenReturn(List.of(active));

        Map<String, Object> result = service.unbind(deviceCode, "teacher-1");

        assertThat(result.get("status")).isEqualTo(Device.STATUS_ONLINE_UNBOUND);
        verify(bindingMapper).updateById(any(DeviceBinding.class));
        verify(deviceMapper).updateById(any(Device.class));
        // P1-1（板块03）：解绑写审计（与 factoryReset 同单点）
        verify(operationMapper).insert(any(DeviceOperation.class));
    }

    // ===== 配置拉取 =====

    @Test
    @DisplayName("回连已存在设备无有效 token → 拒绝（AUDIT-DEEP-002 code-review P0-1）")
    void reportOnlineExistingRequiresToken() {
        Device d = unboundDevice();
        d.setServerUrl("https://mindsafe.school.local");
        when(deviceMapper.selectOne(any())).thenReturn(d);
        when(securityService.validateToken(null, deviceCode)).thenReturn(false);

        assertThatThrownBy(() -> service.reportOnline(deviceCode, "BB-2026-000123", "v1.0", "https://evil.local", null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("token");
    }

    @Test
    @DisplayName("已存在设备携带有效 token → serverUrl 不可改写（仅首次设置，code-review P1-1）")
    void reportOnlineExistingCannotRewriteServerUrl() {
        Device d = unboundDevice();
        d.setServerUrl("https://mindsafe.school.local");
        when(deviceMapper.selectOne(any())).thenReturn(d);
        when(securityService.validateToken("DVC_VALID", deviceCode)).thenReturn(true);
        when(deviceMapper.updateById(any(Device.class))).thenReturn(1);

        service.reportOnline(deviceCode, "BB-2026-000123", "v1.1", "https://evil.local", "DVC_VALID");

        // 捕获 update：serverUrl 不应被改写（保持原值不设置）
        ArgumentCaptor<Device> captor = ArgumentCaptor.forClass(Device.class);
        verify(deviceMapper).updateById(captor.capture());
        assertThat(captor.getValue().getServerUrl()).isNull();
    }

    @Test
    @DisplayName("配置拉取返回服务器地址（未绑定匿名可拉取）")
    void pullConfigReturnsServerUrl() {
        Device d = unboundDevice();
        d.setServerUrl("https://mindsafe.school.local");
        when(deviceMapper.selectOne(any())).thenReturn(d);

        Map<String, Object> config = service.pullConfig(deviceCode, null);

        assertThat(config.get("serverUrl")).isEqualTo("https://mindsafe.school.local");
        assertThat(config.get("heartbeatIntervalSeconds")).isEqualTo(30L);
    }

    @Test
    @DisplayName("配置拉取：已绑定设备无有效 token → 拒绝（AUDIT-DEEP-002）")
    void pullConfigBoundRequiresToken() {
        Device d = unboundDevice();
        d.setStatus(Device.STATUS_ONLINE_BOUND);
        when(deviceMapper.selectOne(any())).thenReturn(d);

        assertThatThrownBy(() -> service.pullConfig(deviceCode, null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("token");
    }

    @Test
    @DisplayName("配置拉取：已绑定设备携带有效 token → 放行（AUDIT-DEEP-002）")
    void pullConfigBoundWithValidToken() {
        Device d = unboundDevice();
        d.setStatus(Device.STATUS_ONLINE_BOUND);
        d.setServerUrl("https://mindsafe.school.local");
        when(deviceMapper.selectOne(any())).thenReturn(d);
        when(securityService.validateToken("DVC_VALID", deviceCode)).thenReturn(true);

        Map<String, Object> config = service.pullConfig(deviceCode, "DVC_VALID");

        assertThat(config.get("serverUrl")).isEqualTo("https://mindsafe.school.local");
    }

    @Test
    @DisplayName("发布就绪加固：无 ACTIVE FAMILY 绑定（解绑后）不下发任何偏好")
    void pullConfigUnboundHasNoPreferences() {
        Device d = unboundDevice();
        when(deviceMapper.selectOne(any())).thenReturn(d);
        when(bindingMapper.selectOne(any())).thenReturn(null);

        Map<String, Object> config = service.pullConfig(deviceCode, null);

        assertThat(config).doesNotContainKey("preferences");
        org.mockito.Mockito.verify(preferenceService, never()).preferencesForPull(any(), any());
    }

    @Test
    @DisplayName("配置拉取：toC FAMILY 绑定下发孩子列表与默认孩子（doing/100 §4.3）")
    void pullConfigFamilyChildren() {
        Device d = unboundDevice();
        d.setStatus(Device.STATUS_ONLINE_BOUND);
        when(deviceMapper.selectOne(any())).thenReturn(d);
        when(securityService.validateToken("DVC_VALID", deviceCode)).thenReturn(true);

        UUID familyId = UUID.randomUUID();
        UUID child1 = UUID.randomUUID();
        UUID child2 = UUID.randomUUID();
        DeviceBinding familyBinding = new DeviceBinding();
        familyBinding.setBindingId(UUID.randomUUID());
        familyBinding.setDeviceId(deviceId);
        familyBinding.setBindType(DeviceBinding.BIND_TYPE_FAMILY);
        familyBinding.setBindTargetId(familyId);
        familyBinding.setStudentId(child1);
        familyBinding.setStatus(DeviceBinding.STATUS_ACTIVE);
        when(bindingMapper.selectOne(any())).thenReturn(familyBinding);

        TocChildProfile p1 = new TocChildProfile();
        p1.setProfileId(child1);
        p1.setFamilyAccountId(familyId);
        p1.setNickname("小明");
        TocChildProfile p2 = new TocChildProfile();
        p2.setProfileId(child2);
        p2.setFamilyAccountId(familyId);
        p2.setNickname("小红");
        when(tocChildProfileMapper.selectList(any())).thenReturn(List.of(p1, p2));

        Map<String, Object> config = service.pullConfig(deviceCode, "DVC_VALID");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> children = (List<Map<String, Object>>) config.get("children");
        assertThat(children).hasSize(2);
        assertThat(children.get(0)).containsEntry("profileId", child1.toString()).containsEntry("nickname", "小明");
        assertThat(config.get("defaultProfileId")).isEqualTo(child1.toString());
    }

    @Test
    @DisplayName("设备凭证续期：HMAC 签名校验通过 → 轮换签发新 token/secret")
    void renewCredentialsOk() {
        when(deviceMapper.selectOne(any())).thenReturn(unboundDevice());
        when(securityService.verifyRequestSignature(deviceCode, "{\"deviceCode\":\"" + deviceCode + "\"}", "1000", "n1", "sig"))
                .thenReturn(true);

        Map<String, Object> result = service.renewCredentials(
                deviceCode, "{\"deviceCode\":\"" + deviceCode + "\"}", "1000", "n1", "sig");

        assertThat(result.get("deviceToken")).isEqualTo("DVC_test_token_abc");
        assertThat(result.get("deviceSecret")).isEqualTo("test-secret");
        verify(securityService).issueCredentials(any(Device.class));
    }

    @Test
    @DisplayName("设备凭证续期：签名校验失败 → 401 拒绝")
    void renewCredentialsRejectsBadSignature() {
        when(deviceMapper.selectOne(any())).thenReturn(unboundDevice());
        when(securityService.verifyRequestSignature(any(), any(), any(), any(), any())).thenReturn(false);

        assertThatThrownBy(() -> service.renewCredentials(deviceCode, "{}", "1", "n", "bad"))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode())
                .isEqualTo(com.mindsafe.common.dto.ErrorCode.UNAUTHORIZED);
    }

    // ===== CFG-008 M13：设备操作（ota/reboot/factory-reset） =====

    @Test
    @DisplayName("ota：受理并登记操作意图")
    void otaAccepted() {
        when(deviceMapper.selectOne(any())).thenReturn(unboundDevice());
        Map<String, Object> result = service.ota(deviceCode, "admin-1");
        assertThat(result.get("action")).isEqualTo("ota");
        assertThat(result.get("operator")).isEqualTo("admin-1");
    }

    @Test
    @DisplayName("reboot：受理")
    void rebootAccepted() {
        when(deviceMapper.selectOne(any())).thenReturn(unboundDevice());
        Map<String, Object> result = service.reboot(deviceCode, "admin-1");
        assertThat(result.get("action")).isEqualTo("reboot");
    }

    @Test
    @DisplayName("factoryReset：解绑全部绑定 + 状态回 UNACTIVATED")
    void factoryResetUnbindsAndResets() {
        Device bound = unboundDevice();
        bound.setStatus(Device.STATUS_ONLINE_BOUND);
        bound.setServerUrl("https://mindsafe.school.local");
        when(deviceMapper.selectOne(any())).thenReturn(bound);

        DeviceBinding active = new DeviceBinding();
        active.setBindingId(UUID.randomUUID());
        active.setStatus(DeviceBinding.STATUS_ACTIVE);
        when(bindingMapper.selectList(any())).thenReturn(List.of(active));

        Map<String, Object> result = service.factoryReset(deviceCode, "admin-1");

        assertThat(result.get("status")).isEqualTo(Device.STATUS_UNACTIVATED);
        assertThat(result.get("unboundCount")).isEqualTo(1);
        verify(bindingMapper).updateById(any(DeviceBinding.class));
        // TOC-UP-027：factoryReset 需显式清空 server_url（updateById 默认 NOT_NULL 会跳过 null）
        verify(deviceMapper).resetFactoryState(eq(deviceId), eq(Device.STATUS_UNACTIVATED), any(Instant.class));
        verify(deviceMapper, never()).updateById(any(Device.class));
        // P1-1（板块03）：factory-reset 审计走同一 auditOperation 单点
        verify(operationMapper).insert(any(DeviceOperation.class));
    }

    @Test
    @DisplayName("TOC-UP-031 unbind/factoryReset 声明 @Transactional（多次写原子性）")
    void deviceWritesAreTransactional() throws Exception {
        assertThat(DeviceService.class.getMethod("unbind", String.class, String.class)
                .getAnnotation(org.springframework.transaction.annotation.Transactional.class))
                .isNotNull();
        assertThat(DeviceService.class.getMethod("factoryReset", String.class, String.class)
                .getAnnotation(org.springframework.transaction.annotation.Transactional.class))
                .isNotNull();
    }

    @Test
    @DisplayName("TOC-UP-032 unbind 对 BizException 不回滚外层事务（隐私删除跳过失败设备不触发 rollback-only）")
    void unbindBizExceptionDoesNotMarkCallerRollbackOnly() throws Exception {
        java.lang.reflect.Method method = DeviceService.class.getMethod("unbind", String.class, String.class);
        org.springframework.transaction.annotation.Transactional ann =
                method.getAnnotation(org.springframework.transaction.annotation.Transactional.class);
        assertThat(ann).isNotNull();
        assertThat(ann.noRollbackFor()).contains(BizException.class);
        org.springframework.transaction.interceptor.TransactionAttribute attr =
                new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()
                        .getTransactionAttribute(method, DeviceService.class);
        assertThat(attr).isNotNull();
        assertThat(attr.rollbackOn(new BizException(10001, "biz"))).isFalse();
    }

    @Test
    @DisplayName("TOC-053 bind 声明 @Transactional(noRollbackFor = BizException)（失败计数/锁定不被回滚）")
    void bindBizExceptionDoesNotRollbackFailureCount() throws Exception {
        java.lang.reflect.Method method = DeviceService.class.getMethod("bind",
                String.class, String.class, UUID.class, UUID.class, String.class, String.class);
        org.springframework.transaction.annotation.Transactional ann =
                method.getAnnotation(org.springframework.transaction.annotation.Transactional.class);
        assertThat(ann).isNotNull();
        assertThat(ann.noRollbackFor()).contains(BizException.class);
        org.springframework.transaction.interceptor.TransactionAttribute attr =
                new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()
                        .getTransactionAttribute(method, DeviceService.class);
        assertThat(attr).isNotNull();
        assertThat(attr.rollbackOn(new BizException(10001, "biz"))).isFalse();
    }

    @Test
    @DisplayName("TOC-053 已绑定设备（锁定后重读）直接拒绝，不再查询验证码")
    void bindRejectedWhenLockedDeviceAlreadyBound() {
        Device bound = unboundDevice();
        bound.setStatus(Device.STATUS_ONLINE_BOUND);
        when(deviceMapper.selectOne(any())).thenReturn(bound);

        assertThatThrownBy(() -> service.bind(deviceCode, DeviceBinding.BIND_TYPE_CLASS,
                UUID.randomUUID(), null, "123456", "teacher-1"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("设备已绑定");
        verify(bindCodeMapper, never()).selectOne(any());
        verify(bindingMapper, never()).insert(any(DeviceBinding.class));
    }

    private static String sha256(String input) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            return java.util.HexFormat.of().formatHex(md.digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
