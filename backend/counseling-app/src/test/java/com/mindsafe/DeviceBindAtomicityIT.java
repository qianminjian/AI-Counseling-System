package com.mindsafe;

import com.mindsafe.common.exception.BizException;
import com.mindsafe.domain.entity.Device;
import com.mindsafe.domain.entity.DeviceBinding;
import com.mindsafe.domain.util.DeviceCodeUtil;
import com.mindsafe.service.device.DeviceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * TOC-053：设备绑定验证码失败计数与并发绑定原子性集成测试（真实 PostgreSQL + Spring 事务代理）。
 * <p>
 * 缺陷 1：{@link DeviceService#bind} 为 {@code @Transactional}（默认对 RuntimeException 回滚），
 * 验证码错误分支在 updateById 累加 fail_count 后抛出 BizException → 整个事务回滚，
 * 失败计数/锁定从未真正落库，3 次失败锁定 5 分钟形同虚设（可无限爆破 6 位验证码）。
 * <p>
 * 缺陷 2：绑定前无锁 isBound 检查 + latestActiveCode FOR UPDATE 仅锁最新一行：
 * 设备同时存在两个未使用验证码 A(旧)/B(新) 时，T1 用 B 绑定提交后，T2 阻塞结束回落命中 A
 * 并再次绑定成功 → 同一设备产生两条 ACTIVE 绑定（可跨家庭/班级）。
 * <p>
 * 本 IT 仅通过公开服务入口 {@link DeviceService} 调用，不依赖内部实现。
 */
class DeviceBindAtomicityIT extends AbstractIntegrationTest {

    private static final String SCHEMA = "tenant_template";

    @Autowired private DataSource dataSource;
    @Autowired private DeviceService deviceService;

    private JdbcTemplate jdbc;
    private final List<UUID> createdDeviceIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
    }

    @AfterEach
    void cleanup() {
        for (UUID deviceId : createdDeviceIds) {
            jdbc.update("DELETE FROM " + SCHEMA + ".device_bindings WHERE device_id = ?", deviceId);
            jdbc.update("DELETE FROM " + SCHEMA + ".device_bind_codes WHERE device_id = ?", deviceId);
            jdbc.update("DELETE FROM " + SCHEMA + ".device WHERE device_id = ?", deviceId);
        }
        createdDeviceIds.clear();
    }

    private Device insertUnboundDevice() {
        UUID deviceId = UUID.randomUUID();
        String sn = "IT" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        String deviceCode = DeviceCodeUtil.generate(sn);
        jdbc.update("INSERT INTO " + SCHEMA + ".device "
                        + "(device_id, device_code, sn, device_type, status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, 'desk_toy', ?, now(), now())",
                deviceId, deviceCode, sn, Device.STATUS_ONLINE_UNBOUND);
        createdDeviceIds.add(deviceId);
        return device(deviceId, deviceCode);
    }

    private static Device device(UUID deviceId, String deviceCode) {
        Device d = new Device();
        d.setDeviceId(deviceId);
        d.setDeviceCode(deviceCode);
        return d;
    }

    @Test
    @DisplayName("TOC-053 验证码错误计数与锁定落库：3 次错误后 fail_count=3、locked_until 非空、正确码也被锁定")
    void wrongCodeFailureCountPersistsAndLocks() {
        Device d = insertUnboundDevice();
        String plainCode = (String) deviceService.createBindCode(d.getDeviceCode(), "it").get("code");
        String wrongCode = "000000".equals(plainCode) ? "000001" : "000000";
        UUID familyId = UUID.randomUUID();

        for (int i = 1; i <= 3; i++) {
            final int attempt = i;
            BizException e = assertThrows(BizException.class, () -> deviceService.bind(
                    d.getDeviceCode(), DeviceBinding.BIND_TYPE_FAMILY, familyId, null, wrongCode, "it"));
            assertThat(e.getMessage()).as("第 %d 次错误提示", attempt).contains("验证码错误");

            Map<String, Object> row = jdbc.queryForMap(
                    "SELECT fail_count, locked_until FROM " + SCHEMA + ".device_bind_codes "
                            + "WHERE device_id = ? ORDER BY created_at DESC LIMIT 1", d.getDeviceId());
            assertThat(((Number) row.get("fail_count")).intValue())
                    .as("第 %d 次错误后 fail_count 应落库", attempt).isEqualTo(attempt);
            if (attempt < 3) {
                assertThat(row.get("locked_until")).as("第 %d 次错误后尚未锁定", attempt).isNull();
            } else {
                assertThat(row.get("locked_until")).as("第 %d 次错误后应锁定", attempt).isNotNull();
            }
        }
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM " + SCHEMA + ".device_bind_codes WHERE device_id = ? AND locked_until > now()",
                Long.class, d.getDeviceId())).isEqualTo(1L);

        // 锁定期内即使提交正确验证码也被拒绝，且不产生绑定
        BizException locked = assertThrows(BizException.class, () -> deviceService.bind(
                d.getDeviceCode(), DeviceBinding.BIND_TYPE_FAMILY, familyId, null, plainCode, "it"));
        assertThat(locked.getMessage()).contains("已锁定");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM " + SCHEMA + ".device_bindings WHERE device_id = ?",
                Long.class, d.getDeviceId())).isZero();
    }

    @Test
    @DisplayName("TOC-053 两个未使用验证码并发绑定同一设备仅 1 个成功且仅 1 条 ACTIVE 绑定（12 轮）")
    void concurrentBindWithTwoActiveCodesCreatesOnlyOneBinding() throws Exception {
        int rounds = 12;
        for (int round = 0; round < rounds; round++) {
            Device d = insertUnboundDevice();
            String codeA = (String) deviceService.createBindCode(d.getDeviceCode(), "it").get("code");
            Thread.sleep(15);
            String codeB = (String) deviceService.createBindCode(d.getDeviceCode(), "it").get("code");
            assertThat(codeA).isNotEqualTo(codeB);

            List<Object> results = raceBind(d.getDeviceCode(), codeA, codeB);

            long successes = results.stream().filter(Map.class::isInstance).count();
            long failures = results.stream().filter(BizException.class::isInstance).count();
            long activeBindings = jdbc.queryForObject(
                    "SELECT count(*) FROM " + SCHEMA + ".device_bindings WHERE device_id = ? AND status = 'ACTIVE'",
                    Long.class, d.getDeviceId());
            long usedCodes = jdbc.queryForObject(
                    "SELECT count(*) FROM " + SCHEMA + ".device_bind_codes WHERE device_id = ? AND used_at IS NOT NULL",
                    Long.class, d.getDeviceId());

            assertThat(successes).as("round %d 成功绑定数", round).isEqualTo(1);
            assertThat(failures).as("round %d 被拒绝数", round).isEqualTo(1);
            assertThat(activeBindings).as("round %d ACTIVE 绑定行数", round).isEqualTo(1);
            assertThat(usedCodes).as("round %d 已消费验证码数", round).isEqualTo(1);
            assertThat(jdbc.queryForObject(
                    "SELECT status FROM " + SCHEMA + ".device WHERE device_id = ?",
                    String.class, d.getDeviceId())).isEqualTo(Device.STATUS_ONLINE_BOUND);

            jdbc.update("DELETE FROM " + SCHEMA + ".device_bindings WHERE device_id = ?", d.getDeviceId());
            jdbc.update("DELETE FROM " + SCHEMA + ".device_bind_codes WHERE device_id = ?", d.getDeviceId());
            jdbc.update("DELETE FROM " + SCHEMA + ".device WHERE device_id = ?", d.getDeviceId());
        }
    }

    /**
     * 并发绑定：线程 1 持最新验证码 B（最新 created_at），线程 2 持较旧验证码 A，同时发起。
     * 旧实现下当线程 1 先取得 B 行锁并提交后，线程 2 的 FOR UPDATE 查询会回落命中 A 并再次绑定成功。
     */
    private List<Object> raceBind(String deviceCode, String codeA, String codeB) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Object> f1 = pool.submit(() -> {
                ready.countDown();
                start.await(10, TimeUnit.SECONDS);
                try {
                    return deviceService.bind(deviceCode, DeviceBinding.BIND_TYPE_FAMILY,
                            UUID.randomUUID(), null, codeB, "it-1");
                } catch (Exception e) {
                    return e;
                }
            });
            Future<Object> f2 = pool.submit(() -> {
                ready.countDown();
                start.await(10, TimeUnit.SECONDS);
                try {
                    return deviceService.bind(deviceCode, DeviceBinding.BIND_TYPE_FAMILY,
                            UUID.randomUUID(), null, codeA, "it-2");
                } catch (Exception e) {
                    return e;
                }
            });
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Object> results = new ArrayList<>();
            results.add(f1.get(30, TimeUnit.SECONDS));
            results.add(f2.get(30, TimeUnit.SECONDS));
            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
