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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TOC-054：设备在线状态回写与绑定态变更并发原子性集成测试（真实 PostgreSQL + Spring 事务代理）。
 * <p>
 * 缺陷 1：{@link DeviceService#reportOnline} 无事务、无行锁：先无锁读取 device.status 计算 bound，
 * 再整行回写 status。与 {@link DeviceService#bind}/{@link DeviceService#unbind}/
 * {@link DeviceService#factoryReset}（均以设备行锁串行化）交错时发生丢失更新：
 * <ul>
 *   <li>bind 提交后被回写覆盖回 ONLINE_UNBOUND（已绑定设备 pullConfig 不下发孩子/偏好）；</li>
 *   <li>unbind/factoryReset 提交后被回写复活为 ONLINE_BOUND（无 ACTIVE 绑定却 isBound=true，
 *       设备永久无法再次生成绑定码/绑定）。</li>
 * </ul>
 * 缺陷 2：{@link DeviceService#createBindCode} 无锁读取绑定态后插入验证码，与并发 bind 交错时
 * 在 bind 提交后仍为已绑定设备生成一条明文验证码。
 * <p>
 * 缺陷 3：并发首次 reportOnline（设备尚不存在）同时插入同一 device_code/sn，
 * 后到请求撞唯一约束抛 DuplicateKeyException（500）而非业务异常。
 * <p>
 * 测试用 TransactionTemplate 持有一个未提交的 bind/unbind/factoryReset 事务（设备行锁被持有、
 * 状态更新未提交），同时从另一线程发起 reportOnline/createBindCode，确定性复现交错窗口。
 */
class DeviceStateAtomicityIT extends AbstractIntegrationTest {

    private static final String SCHEMA = "tenant_template";

    @Autowired private DataSource dataSource;
    @Autowired private DeviceService deviceService;
    @Autowired private PlatformTransactionManager transactionManager;

    private JdbcTemplate jdbc;
    private final List<String> createdDeviceCodes = new ArrayList<>();

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
    }

    @AfterEach
    void cleanup() {
        for (String code : createdDeviceCodes) {
            jdbc.update("DELETE FROM " + SCHEMA + ".device_bindings WHERE device_id IN "
                    + "(SELECT device_id FROM " + SCHEMA + ".device WHERE device_code = ?)", code);
            jdbc.update("DELETE FROM " + SCHEMA + ".device_bind_codes WHERE device_id IN "
                    + "(SELECT device_id FROM " + SCHEMA + ".device WHERE device_code = ?)", code);
            jdbc.update("DELETE FROM " + SCHEMA + ".device_operations WHERE device_code = ?", code);
            jdbc.update("DELETE FROM " + SCHEMA + ".device WHERE device_code = ?", code);
        }
        createdDeviceCodes.clear();
    }

    private RegisteredDevice registerNewDevice() {
        String sn = "IT" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        String deviceCode = DeviceCodeUtil.generate(sn);
        createdDeviceCodes.add(deviceCode);
        Map<String, Object> result = deviceService.reportOnline(deviceCode, sn, "v1.0.0", "https://it.local", null);
        String token = (String) result.get("deviceToken");
        UUID deviceId = jdbc.queryForObject(
                "SELECT device_id FROM " + SCHEMA + ".device WHERE device_code = ?", UUID.class, deviceCode);
        return new RegisteredDevice(deviceId, deviceCode, sn, token);
    }

    private String deviceStatus(UUID deviceId) {
        return jdbc.queryForObject(
                "SELECT status FROM " + SCHEMA + ".device WHERE device_id = ?", String.class, deviceId);
    }

    private long activeBindingCount(UUID deviceId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM " + SCHEMA + ".device_bindings WHERE device_id = ? AND status = 'ACTIVE'",
                Long.class, deviceId);
    }

    /**
     * 在未提交事务内执行 txWork（持有设备行锁），随后从另一线程发起 concurrentWork 并等待其进入
     * 竞态窗口，最后提交事务并返回并发调用结果（异常以返回值形式返回）。
     */
    private Object raceWithOpenTransaction(Runnable txWork, Callable<Object> concurrentWork) throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        AtomicReference<Future<Object>> concurrent = new AtomicReference<>();
        try {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                txWork.run();
                concurrent.set(pool.submit(concurrentWork));
                sleepQuietly(800);
            });
            return concurrent.get().get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private Callable<Object> reportOnlineDuring(RegisteredDevice d) {
        return () -> {
            try {
                return deviceService.reportOnline(d.deviceCode(), d.sn(), "v2.0.0", null, d.token());
            } catch (Exception e) {
                return e;
            }
        };
    }

    @Test
    @DisplayName("TOC-054 reportOnline 与并发 bind 交错不回写 ONLINE_UNBOUND（设备保持 ONLINE_BOUND）")
    void reportOnlineDuringBindKeepsOnlineBound() throws Exception {
        RegisteredDevice d = registerNewDevice();
        String code = (String) deviceService.createBindCode(d.deviceCode(), "it").get("code");
        UUID familyId = UUID.randomUUID();

        Object result = raceWithOpenTransaction(
                () -> deviceService.bind(d.deviceCode(), DeviceBinding.BIND_TYPE_FAMILY,
                        familyId, null, code, "it"),
                reportOnlineDuring(d));

        assertThat(result).isInstanceOf(Map.class);
        assertThat(((Map<?, ?>) result).get("status")).isEqualTo(Device.STATUS_ONLINE_BOUND);
        assertThat(deviceStatus(d.deviceId())).isEqualTo(Device.STATUS_ONLINE_BOUND);
        assertThat(activeBindingCount(d.deviceId())).isEqualTo(1L);
    }

    @Test
    @DisplayName("TOC-054 reportOnline 与并发 unbind 交错不复活 ONLINE_BOUND（不产生无绑定却已绑定的僵死态）")
    void reportOnlineDuringUnbindDoesNotResurrectBoundStatus() throws Exception {
        RegisteredDevice d = registerNewDevice();
        String code = (String) deviceService.createBindCode(d.deviceCode(), "it").get("code");
        deviceService.bind(d.deviceCode(), DeviceBinding.BIND_TYPE_FAMILY,
                UUID.randomUUID(), null, code, "it");

        Object result = raceWithOpenTransaction(
                () -> deviceService.unbind(d.deviceCode(), "it"),
                reportOnlineDuring(d));

        assertThat(result).isInstanceOf(Map.class);
        assertThat(((Map<?, ?>) result).get("status")).isEqualTo(Device.STATUS_ONLINE_UNBOUND);
        assertThat(deviceStatus(d.deviceId())).isEqualTo(Device.STATUS_ONLINE_UNBOUND);
        assertThat(activeBindingCount(d.deviceId())).isZero();
        // 未误标为已绑定：解绑后仍可重新生成绑定码
        Map<String, Object> rebind = deviceService.createBindCode(d.deviceCode(), "it");
        assertThat((String) rebind.get("code")).matches("^\\d{6}$");
    }

    @Test
    @DisplayName("TOC-054 reportOnline 与并发 factoryReset 交错不复活 ONLINE_BOUND（无绑定却误标已绑定）")
    void reportOnlineDuringFactoryResetDoesNotResurrectBoundStatus() throws Exception {
        RegisteredDevice d = registerNewDevice();
        String code = (String) deviceService.createBindCode(d.deviceCode(), "it").get("code");
        deviceService.bind(d.deviceCode(), DeviceBinding.BIND_TYPE_FAMILY,
                UUID.randomUUID(), null, code, "it");

        Object result = raceWithOpenTransaction(
                () -> deviceService.factoryReset(d.deviceCode(), "it"),
                reportOnlineDuring(d));

        assertThat(result).isInstanceOf(Map.class);
        assertThat(((Map<?, ?>) result).get("status")).isEqualTo(Device.STATUS_ONLINE_UNBOUND);
        assertThat(deviceStatus(d.deviceId())).isEqualTo(Device.STATUS_ONLINE_UNBOUND);
        assertThat(activeBindingCount(d.deviceId())).isZero();
    }

    @Test
    @DisplayName("TOC-054 并发首次上线撞唯一约束：后到请求返回业务异常（token 校验）而非 DuplicateKeyException 500")
    void concurrentFirstReportOnlineConflictReturnsBizException() throws Exception {
        String sn = "IT" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        String deviceCode = DeviceCodeUtil.generate(sn);
        createdDeviceCodes.add(deviceCode);
        UUID deviceId = UUID.randomUUID();
        ExecutorService pool = Executors.newSingleThreadExecutor();
        AtomicReference<Future<Object>> concurrent = new AtomicReference<>();
        try {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                jdbc.update("INSERT INTO " + SCHEMA + ".device "
                                + "(device_id, device_code, sn, device_type, status, created_at, updated_at) "
                                + "VALUES (?, ?, ?, 'desk_toy', ?, now(), now())",
                        deviceId, deviceCode, sn, Device.STATUS_ONLINE_UNBOUND);
                concurrent.set(pool.submit(() -> {
                    try {
                        return deviceService.reportOnline(deviceCode, sn, "v1.0.0", "https://it.local", null);
                    } catch (Exception e) {
                        return e;
                    }
                }));
                sleepQuietly(800);
            });
            Object result = concurrent.get().get(30, TimeUnit.SECONDS);
            assertThat(result).isInstanceOf(BizException.class);
            assertThat(((BizException) result).getMessage()).contains("token");
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM " + SCHEMA + ".device WHERE device_code = ?", Long.class, deviceCode))
                .isEqualTo(1L);
        assertThat(deviceStatus(deviceId)).isEqualTo(Device.STATUS_ONLINE_UNBOUND);
    }

    @Test
    @DisplayName("TOC-054 并发 bind 期间 createBindCode 等锁后按最新绑定态拒绝（不再为已绑定设备生成验证码）")
    void createBindCodeDuringBindRejectedAfterLock() throws Exception {
        RegisteredDevice d = registerNewDevice();
        String code = (String) deviceService.createBindCode(d.deviceCode(), "it").get("code");

        Object result = raceWithOpenTransaction(
                () -> deviceService.bind(d.deviceCode(), DeviceBinding.BIND_TYPE_FAMILY,
                        UUID.randomUUID(), null, code, "it"),
                () -> {
                    try {
                        return deviceService.createBindCode(d.deviceCode(), "it");
                    } catch (Exception e) {
                        return e;
                    }
                });

        assertThat(result).isInstanceOf(BizException.class);
        assertThat(((BizException) result).getMessage()).contains("已绑定");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM " + SCHEMA + ".device_bind_codes WHERE device_id = ?",
                Long.class, d.deviceId())).isEqualTo(1L);
    }

    private record RegisteredDevice(UUID deviceId, String deviceCode, String sn, String token) {}
}
